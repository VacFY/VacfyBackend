package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiGateway;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiRequest;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiResult;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiTask;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs.PredictExplanationOutput;
import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;
import com.dev.vacfy.intelligence.domain.model.aggregates.ForecastEvent;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Forecast;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.*;
import com.dev.vacfy.intelligence.domain.model.views.PredictionViews.ExplanationView;
import com.dev.vacfy.intelligence.domain.model.views.PredictionViews.PredictionView;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProcedureView;
import com.dev.vacfy.intelligence.domain.services.ForecastAdvisoryPolicy;
import com.dev.vacfy.intelligence.domain.services.IntelligenceTexts;
import com.dev.vacfy.intelligence.domain.services.PredictiveEngine;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.ForecastEventRepository;
import com.dev.vacfy.monitoring.interfaces.acl.AlertChangedEvent;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.ContainerRangeData;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import com.dev.vacfy.monitoring.interfaces.acl.TelemetryAcceptedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * VacTy Predictive Intelligence. Con cada lectura válida recalcula el pronóstico (código, sin IA), guarda los
 * cambios de nivel para evaluarlo y abre o cierra el aviso preventivo RISK_FORECAST. La IA solo explica el
 * pronóstico cuando alguien lo pide; si no está disponible, la explicación sale de una plantilla.
 */
@Service
public class PredictService {
    private static final Logger LOGGER = LoggerFactory.getLogger(PredictService.class);
    private static final Duration STALE_AFTER = Duration.ofSeconds(60);
    private static final Duration LEVEL_EVENT_THROTTLE = Duration.ofSeconds(30);
    private static final Duration EXPLANATION_TTL = Duration.ofMinutes(10);

    private final MonitoringContextFacade monitoring;
    private final PredictiveEngine engine;
    private final ForecastAdvisoryPolicy advisoryPolicy;
    private final ProtocolService protocols;
    private final AiGateway ai;
    private final ForecastEventRepository events;
    private final AccessGuard accessGuard;
    private final Duration retention;
    private final TelemetryWindow window;
    private final Clock clock = Clock.systemUTC();

    private final Map<String, Forecast> latest = new ConcurrentHashMap<>();
    private final Map<String, ForecastAdvisoryPolicy.State> states = new ConcurrentHashMap<>();
    private final Map<String, Instant> lastLevelEvent = new ConcurrentHashMap<>();
    private final Map<String, CachedExplanation> explanations = new ConcurrentHashMap<>();

    private record CachedExplanation(String key, ExplanationView view, Instant at) { }

    public PredictService(MonitoringContextFacade monitoring, PredictiveEngine engine, ForecastAdvisoryPolicy advisoryPolicy,
                          ProtocolService protocols, AiGateway ai, ForecastEventRepository events, AccessGuard accessGuard,
                          @Value("${vacty.intelligence.predict.retention-minutes:20}") int retentionMinutes) {
        this.monitoring = monitoring;
        this.engine = engine;
        this.advisoryPolicy = advisoryPolicy;
        this.protocols = protocols;
        this.ai = ai;
        this.events = events;
        this.accessGuard = accessGuard;
        this.retention = Duration.ofMinutes(Math.max(retentionMinutes, engine.getSettings().windowMinutes() + 1));
        this.window = new TelemetryWindow(this.retention);
    }

    // ------------------------------------------------------------------ eventos de monitoreo

    @EventListener
    public void onTelemetry(TelemetryAcceptedEvent event) {
        try {
            window.add(event.contenedor(), new ReadingPoint(event.temperatura(), event.receivedAt()));
            ForecastAdvisoryPolicy.State state = state(event.contenedor());
            synchronized (state) {
                Forecast forecast = compute(event.contenedor(), event.receivedAt());
                Forecast previous = latest.put(event.contenedor(), forecast);
                recordLevelChange(previous, forecast);
                applyAdvisory(state, forecast);
            }
        } catch (Exception e) {
            LOGGER.warn("No se pudo calcular el pronóstico de {}; el monitoreo sigue igual", event.contenedor(), e);
        }
    }

    @Async
    @EventListener
    public void onAlert(AlertChangedEvent event) {
        if (!"OUT_OF_RANGE".equals(event.type()) || !event.isOpened()) return;
        try {
            Forecast forecast = latest.get(event.contenedor());
            events.save(new ForecastEvent(event.contenedor(), ForecastEvent.Kind.EXCURSION,
                    forecast == null ? null : forecast.level().name(), null, forecast == null ? null : forecast.pattern().name(),
                    null, null, forecast == null ? null : forecast.temperature(), event.alertId(), event.startedAt()));
            ForecastAdvisoryPolicy.State state = state(event.contenedor());
            synchronized (state) {
                if (monitoring.resolveForecastAdvisory(event.contenedor(),
                        "Se abrió la alerta de temperatura fuera de rango: siga esa alerta.")) {
                    record(event.contenedor(), ForecastEvent.Kind.AVISO_CERRADO, forecast);
                }
                state.setAdvisoryOpen(false);
            }
        } catch (Exception e) {
            LOGGER.warn("No se pudo registrar la excursión del termo {}", event.contenedor(), e);
        }
    }

    // ------------------------------------------------------------------ consultas

    public PredictionView current(Caller caller, String contenedor) {
        String codigo = contenedor == null ? null : contenedor.trim();
        accessGuard.requireContainer(caller, codigo);
        if (!monitoring.containerExists(codigo)) throw IntelligenceException.notFound("El termo " + codigo + " no está registrado.");
        return view(currentForecast(codigo));
    }

    public ExplanationView explain(Caller caller, String contenedor) {
        String codigo = contenedor == null ? null : contenedor.trim();
        accessGuard.requireContainer(caller, codigo);
        if (!monitoring.containerExists(codigo)) throw IntelligenceException.notFound("El termo " + codigo + " no está registrado.");
        Forecast forecast = currentForecast(codigo);
        ProcedureView procedure = protocols.procedure(forecast.procedureCode()).orElse(null);
        String key = cacheKey(forecast, procedure);
        CachedExplanation cached = explanations.get(codigo);
        if (cached != null && cached.key().equals(key) && cached.at().plus(EXPLANATION_TTL).isAfter(clock.instant())) {
            return cached.view();
        }

        AiResult<PredictExplanationOutput> result = ai.generate(
                new AiRequest(AiTask.PREDICT_EXPLAIN, facts(forecast, procedure), caller.userId(), "PREDICTION", codigo),
                PredictExplanationOutput.class);
        ExplanationView view;
        if (result.isOk()) {
            PredictExplanationOutput out = result.value();
            view = new ExplanationView(codigo, "IA", out.resumen(), out.pasos(),
                    out.requiereSupervisor() || forecast.level() == RiskLevel.ALTO, forecast.level().name(),
                    forecast.computedAt(), procedure, result.model(), result.promptVersion(), null,
                    IntelligenceTexts.FORECAST_DISCLAIMER);
            explanations.put(codigo, new CachedExplanation(key, view, clock.instant()));
        } else {
            view = templateExplanation(forecast, procedure, result.message());
        }
        return view;
    }

    // ------------------------------------------------------------------ cálculo

    private Forecast currentForecast(String contenedor) {
        Forecast forecast = latest.get(contenedor);
        Instant now = clock.instant();
        if (forecast != null && forecast.computedAt().plus(STALE_AFTER).isAfter(now)) return forecast;
        if (window.isEmpty(contenedor)) {
            window.seedIfEmpty(contenedor, monitoring.readings(contenedor, now.minus(retention), now).stream()
                    .map(r -> new ReadingPoint(r.temperatura(), r.at())).toList());
        }
        // Al consultar no se mueve el aviso preventivo: eso solo lo hacen las lecturas nuevas
        forecast = compute(contenedor, now);
        latest.put(contenedor, forecast);
        return forecast;
    }

    private Forecast compute(String contenedor, Instant now) {
        ContainerRangeData range = monitoring.range(contenedor);
        return engine.forecast(contenedor, window.snapshot(contenedor),
                ForecastRange.of(range.minTemp(), range.maxTemp(), range.freezeSensitive(), range.heatSensitive(), range.profileName()),
                now);
    }

    private void recordLevelChange(Forecast previous, Forecast current) {
        if (previous == null) return;
        boolean changed = previous.level() != current.level() || previous.estimable() != current.estimable();
        if (!changed) return;
        boolean involvesHigh = previous.level() == RiskLevel.ALTO || current.level() == RiskLevel.ALTO;
        Instant last = lastLevelEvent.get(current.contenedor());
        if (!involvesHigh && last != null && last.plus(LEVEL_EVENT_THROTTLE).isAfter(current.computedAt())) return;
        lastLevelEvent.put(current.contenedor(), current.computedAt());
        events.save(new ForecastEvent(current.contenedor(), ForecastEvent.Kind.NIVEL,
                current.estimable() ? current.level().name() : "SIN_DATOS",
                previous.estimable() ? previous.level().name() : "SIN_DATOS",
                current.pattern().name(), current.minutesToLimit(), current.confidence(), current.temperature(), null,
                current.computedAt()));
    }

    private void applyAdvisory(ForecastAdvisoryPolicy.State state, Forecast forecast) {
        ForecastAdvisoryPolicy.Action action = advisoryPolicy.next(state, forecast);
        if (action == ForecastAdvisoryPolicy.Action.NONE) return;
        String contenedor = forecast.contenedor();
        if (state.getAdvisoryOpen() == null) state.setAdvisoryOpen(monitoring.hasOpenForecastAdvisory(contenedor));
        if (action == ForecastAdvisoryPolicy.Action.OPEN) {
            if (Boolean.TRUE.equals(state.getAdvisoryOpen())) return;
            if (monitoring.openForecastAdvisory(contenedor, "Riesgo de salida de rango en termo " + contenedor,
                    advisoryMessage(forecast), forecast.temperature())) {
                record(contenedor, ForecastEvent.Kind.AVISO_ABIERTO, forecast);
            }
            state.setAdvisoryOpen(true);
        } else {
            if (Boolean.FALSE.equals(state.getAdvisoryOpen())) return;
            String message = forecast.estimable()
                    ? "La tendencia se estabilizó: el pronóstico ya no indica riesgo."
                    : "Sin lecturas suficientes para mantener el pronóstico: revise el sensor.";
            if (monitoring.resolveForecastAdvisory(contenedor, message)) {
                record(contenedor, ForecastEvent.Kind.AVISO_CERRADO, forecast);
            }
            state.setAdvisoryOpen(false);
        }
    }

    private void record(String contenedor, ForecastEvent.Kind kind, Forecast f) {
        events.save(new ForecastEvent(contenedor, kind, f == null ? null : f.level().name(), null,
                f == null ? null : f.pattern().name(), f == null ? null : f.minutesToLimit(),
                f == null ? null : f.confidence(), f == null ? null : f.temperature(), null, clock.instant()));
    }

    static String advisoryMessage(Forecast f) {
        StringBuilder sb = new StringBuilder("Pronóstico: ");
        if (f.minutesToLimit() != null) {
            sb.append(String.format(IntelligenceTexts.ES, "si la tendencia sigue, saldría del rango %.1f – %.1f °C en ~%d min. ",
                    f.rangeMin(), f.rangeMax(), Math.max(1, Math.round(f.minutesToLimit()))));
        } else {
            sb.append(String.format(IntelligenceTexts.ES, "riesgo alto de salir del rango %.1f – %.1f °C. ", f.rangeMin(), f.rangeMax()));
        }
        sb.append(String.join(" ", f.factors().stream().limit(2).toList()));
        sb.append(" Revise el termo de forma preventiva. No es una garantía de excursión.");
        return sb.toString();
    }

    private ForecastAdvisoryPolicy.State state(String contenedor) {
        return states.computeIfAbsent(contenedor, k -> new ForecastAdvisoryPolicy.State());
    }

    // ------------------------------------------------------------------ vistas y plantillas

    private PredictionView view(Forecast f) {
        ProcedureView procedure = protocols.procedure(f.procedureCode()).orElse(null);
        return new PredictionView(f.contenedor(), f.level().name(), f.pattern().name(), f.cause() == null ? null : f.cause().name(),
                f.temperature(), f.rangeMin(), f.rangeMax(), f.profileName(), round(f.slopePerMinute(), 3),
                round(f.acceleration(), 3), f.minutesToLimit() == null ? null : round(f.minutesToLimit(), 1),
                round(f.confidence(), 2), f.openings(), f.factors(), f.estimable(), f.outOfRange(), f.windowMinutes(),
                f.quality(), f.computedAt(), procedure, IntelligenceTexts.FORECAST_DISCLAIMER);
    }

    private ExplanationView templateExplanation(Forecast f, ProcedureView procedure, String aiMessage) {
        String summary;
        if (!f.estimable()) {
            summary = f.factors().isEmpty() ? "El riesgo no puede estimarse con los datos actuales." : f.factors().getFirst();
        } else {
            String trend = switch (f.pattern()) {
                case CALENTAMIENTO -> "la temperatura está subiendo";
                case ENFRIAMIENTO -> "la temperatura está bajando";
                case OSCILACION -> "la temperatura oscila como cuando se abre el termo";
                default -> "la temperatura está estable";
            };
            String cross = f.minutesToLimit() == null ? "Con la tendencia actual no se estima un cruce del límite."
                    : f.outOfRange() ? "La temperatura ya está fuera del rango del termo."
                    : String.format(IntelligenceTexts.ES, "Si la tendencia se mantiene, cruzaría el límite en ~%d min.",
                    Math.max(1, Math.round(f.minutesToLimit())));
            summary = String.format(IntelligenceTexts.ES, "Riesgo %s: %s. %s", f.level().name().toLowerCase(IntelligenceTexts.ES), trend, cross);
        }
        List<String> steps = new ArrayList<>();
        if (procedure != null) {
            for (String sentence : procedure.text().split("(?<=\\.)\\s+")) {
                if (!sentence.isBlank()) steps.add(sentence.strip());
            }
        }
        if (steps.isEmpty()) steps.add("Siga el protocolo de cadena de frío de su establecimiento.");
        return new ExplanationView(f.contenedor(), "PLANTILLA", summary, steps, f.level() == RiskLevel.ALTO, f.level().name(),
                f.computedAt(), procedure, null, AiTask.PREDICT_EXPLAIN.promptVersion(), aiMessage, IntelligenceTexts.FORECAST_DISCLAIMER);
    }

    /** Hechos para la IA: solo números del pronóstico y el procedimiento (sin datos personales). */
    private static Map<String, Object> facts(Forecast f, ProcedureView procedure) {
        Map<String, Object> pronostico = new LinkedHashMap<>();
        pronostico.put("nivel", f.level().name());
        pronostico.put("patron", f.pattern().name());
        pronostico.put("haciaLimite", f.cause() == null ? null : f.cause().name());
        pronostico.put("temperaturaActual", f.temperature());
        pronostico.put("pendienteGradosPorMinuto", round(f.slopePerMinute(), 3));
        pronostico.put("aceleracion", round(f.acceleration(), 3));
        pronostico.put("minutosAlLimiteSiSigueLaTendencia", f.minutesToLimit() == null ? null : round(f.minutesToLimit(), 1));
        pronostico.put("confianza", round(f.confidence(), 2));
        pronostico.put("oscilacionesCompatiblesConAperturas", f.openings());
        pronostico.put("fueraDeRango", f.outOfRange());
        pronostico.put("estimable", f.estimable());
        pronostico.put("factores", f.factors());
        pronostico.put("lecturasUsadas", f.quality().points());
        pronostico.put("ventanaMinutos", f.windowMinutes());

        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("termo", f.contenedor());
        facts.put("rango", Map.of("minimo", f.rangeMin(), "maximo", f.rangeMax(), "perfil", String.valueOf(f.profileName())));
        facts.put("pronostico", pronostico);
        if (procedure != null) {
            facts.put("procedimientoSugerido", Map.of("codigo", procedure.code(), "version", procedure.version(),
                    "aprobado", procedure.approved(), "texto", procedure.text()));
        }
        return facts;
    }

    private static String cacheKey(Forecast f, ProcedureView procedure) {
        long minutes = f.minutesToLimit() == null ? -1 : Math.round(f.minutesToLimit() / 2.0);
        long temp = f.temperature() == null ? Long.MIN_VALUE : Math.round(f.temperature() * 2);
        return f.level() + "|" + f.pattern() + "|" + minutes + "|" + temp + "|"
                + (procedure == null ? "-" : procedure.code() + "@" + procedure.version());
    }

    private static double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }
}
