package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiGateway;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiRequest;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiResult;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiTask;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs.IncidentAnalysisOutput;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs.IncidentQuestionsOutput;
import com.dev.vacfy.intelligence.application.internal.support.Json;
import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;
import com.dev.vacfy.intelligence.domain.model.aggregates.Incident;
import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentAnalysis;
import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentEvidence;
import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentQuestion;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.intelligence.domain.model.valueobjects.FactKey;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.ReadingPoint;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentFacts;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.*;
import com.dev.vacfy.intelligence.domain.model.views.IncidentViews.*;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProtocolFragment;
import com.dev.vacfy.intelligence.domain.services.AnalysisRules;
import com.dev.vacfy.intelligence.domain.services.IncidentFactsCalculator;
import com.dev.vacfy.intelligence.domain.services.IntelligenceTexts;
import com.dev.vacfy.intelligence.domain.services.QuestionPlanner;
import com.dev.vacfy.intelligence.domain.services.QuestionPlanner.QuestionDraft;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.*;
import com.dev.vacfy.monitoring.interfaces.acl.AlertChangedEvent;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.*;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import com.fasterxml.jackson.core.type.TypeReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * VacTy Incident Intelligence. Convierte una alerta térmica en un expediente: hechos calculados por código
 * (lecturas, vacíos, lotes potencialmente expuestos), preguntas al personal (propuestas por la IA dentro de una
 * lista cerrada, o del banco fijo sin IA), hipótesis no confirmadas con evidencias y revisión del supervisor.
 */
@Service
public class IncidentService {
    private static final Logger LOGGER = LoggerFactory.getLogger(IncidentService.class);
    private static final Set<String> INVESTIGABLE = Set.of("OUT_OF_RANGE", "RAPID_CHANGE", "SENSOR_OFFLINE", "INVALID_READING");
    private static final int QUESTIONS_PER_TURN = 3;

    private final MonitoringContextFacade monitoring;
    private final AccessGuard accessGuard;
    private final AiGateway ai;
    private final ProtocolService protocols;
    private final IncidentRepository incidents;
    private final IncidentEvidenceRepository evidence;
    private final IncidentQuestionRepository questions;
    private final IncidentAnalysisRepository analyses;
    private final ZoneId zone;
    private final int maxQuestions;
    private final Duration contextBefore;
    private final Duration contextAfter;
    private final long gapSeconds;
    private final Clock clock = Clock.systemUTC();
    private final Map<Long, Object> locks = new ConcurrentHashMap<>();
    private final Object openLock = new Object();

    public IncidentService(MonitoringContextFacade monitoring, AccessGuard accessGuard, AiGateway ai, ProtocolService protocols,
                           IncidentRepository incidents, IncidentEvidenceRepository evidence, IncidentQuestionRepository questions,
                           IncidentAnalysisRepository analyses, ZoneId zone,
                           @Value("${vacty.intelligence.incident.max-questions:8}") int maxQuestions,
                           @Value("${vacty.intelligence.incident.context-before-minutes:30}") int beforeMinutes,
                           @Value("${vacty.intelligence.incident.context-after-minutes:15}") int afterMinutes,
                           @Value("${vacty.intelligence.incident.gap-seconds:90}") long gapSeconds) {
        this.monitoring = monitoring;
        this.accessGuard = accessGuard;
        this.ai = ai;
        this.protocols = protocols;
        this.incidents = incidents;
        this.evidence = evidence;
        this.questions = questions;
        this.analyses = analyses;
        this.zone = zone;
        this.maxQuestions = Math.max(1, maxQuestions);
        this.contextBefore = Duration.ofMinutes(Math.max(0, beforeMinutes));
        this.contextAfter = Duration.ofMinutes(Math.max(0, afterMinutes));
        this.gapSeconds = Math.max(30, gapSeconds);
    }

    // ------------------------------------------------------------------ eventos de monitoreo

    /** Cada OUT_OF_RANGE abre un incidente; al cerrarse la alerta se completa la ventana y se recalculan los hechos. */
    @Async
    @EventListener
    public void onAlert(AlertChangedEvent event) {
        if (!"OUT_OF_RANGE".equals(event.type())) return;
        try {
            if (event.isOpened()) {
                monitoring.alert(event.alertId()).ifPresent(alert -> openFromAlert(alert, Caller.SYSTEM));
            } else if (event.isResolved()) {
                incidents.findByAlertId(event.alertId()).ifPresent(incident -> {
                    synchronized (lock(incident.getId())) {
                        Incident fresh = incidents.findById(incident.getId()).orElse(incident);
                        fresh.closeWindow(event.resolvedAt(), clock.instant());
                        incidents.save(fresh);
                        refreshFacts(fresh);
                    }
                });
            }
        } catch (Exception e) {
            LOGGER.warn("No se pudo actualizar el incidente de la alerta {}", event.alertId(), e);
        }
    }

    // ------------------------------------------------------------------ comandos

    public IncidentDossierView create(Caller caller, Long alertId) {
        if (alertId == null) throw IntelligenceException.invalid("Indique la alerta (alertId).");
        AlertData alert = monitoring.alert(alertId)
                .orElseThrow(() -> IntelligenceException.notFound("La alerta " + alertId + " no existe."));
        accessGuard.requireContainer(caller, alert.contenedor());
        if (!INVESTIGABLE.contains(alert.type())) {
            throw IntelligenceException.invalid("Solo se investigan alertas de temperatura o del sensor (no " + alert.type() + ").");
        }
        return dossier(openFromAlert(alert, caller.userId()));
    }

    public QuestionTurnView nextQuestions(Caller caller, Long id) {
        Incident incident = load(caller, id);
        synchronized (lock(id)) {
            incident = reload(incident);
            requireEditable(incident);
            List<IncidentQuestion> all = questions.findByIncidentIdOrderByIdAsc(id);
            List<IncidentQuestion> pending = all.stream().filter(q -> q.getStatus() == QuestionStatus.PENDIENTE).toList();
            if (!pending.isEmpty()) return turn(incident, pending, false, null, "EXISTENTES", null);

            int asked = all.size();
            if (asked >= maxQuestions) {
                incident.endQuestions(ClosingReason.LIMITE_PREGUNTAS, clock.instant());
                incidents.save(incident);
                return turn(incident, List.of(), true, ClosingReason.LIMITE_PREGUNTAS.name(), null, null);
            }
            int limit = Math.min(QUESTIONS_PER_TURN, maxQuestions - asked);
            Set<FactKey> used = all.stream().map(q -> FactKey.fromKey(q.getFactKey())).flatMap(Optional::stream)
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(FactKey.class)));

            List<IncidentEvidence> facts = evidence.findByIncidentIdOrderByIdAsc(id);
            AiResult<IncidentQuestionsOutput> result = ai.generate(new AiRequest(AiTask.INCIDENT_QUESTIONS,
                    questionFacts(incident, facts, all, used, limit), caller.userId(), "INCIDENT", String.valueOf(id)),
                    IncidentQuestionsOutput.class);

            List<QuestionDraft> drafts = List.of();
            String generatedBy = null;
            String aiMessage = null;
            if (result.isOk()) {
                drafts = QuestionPlanner.acceptSuggested(result.value().preguntas().stream()
                        .map(p -> new QuestionPlanner.SuggestedQuestion(p.factKey(), p.texto(), p.tipoRespuesta(), p.opciones(), p.motivo()))
                        .toList(), used, limit);
                if (drafts.isEmpty() && Boolean.TRUE.equals(result.value().informacionSuficiente())) {
                    incident.endQuestions(ClosingReason.SIN_MAS_PREGUNTAS, clock.instant());
                    incidents.save(incident);
                    return turn(incident, List.of(), true, ClosingReason.SIN_MAS_PREGUNTAS.name(), "IA", null);
                }
                if (drafts.isEmpty()) ai.markRejected(result.interactionId(), "ninguna pregunta válida o nueva");
                generatedBy = "IA";
            } else {
                aiMessage = result.message();
            }
            if (drafts.isEmpty()) {
                drafts = QuestionPlanner.fromBank(incident.getCause(), used, limit);
                generatedBy = "BANCO";
            }
            if (drafts.isEmpty()) {
                incident.endQuestions(ClosingReason.SIN_MAS_PREGUNTAS, clock.instant());
                incidents.save(incident);
                return turn(incident, List.of(), true, ClosingReason.SIN_MAS_PREGUNTAS.name(), generatedBy, aiMessage);
            }
            Instant now = clock.instant();
            List<IncidentQuestion> saved = new ArrayList<>();
            for (QuestionDraft d : drafts) {
                saved.add(questions.save(new IncidentQuestion(id, d.factKey().key(), d.text(), d.type(),
                        d.options().isEmpty() ? null : String.join("|", d.options()), d.reason(), d.origin(), now)));
            }
            incident.startInvestigation(now);
            incident.addQuestions(saved.size(), now);
            incidents.save(incident);
            return turn(incident, saved, false, null, generatedBy, aiMessage);
        }
    }

    /** Respuesta a una pregunta. clientId (opcional) evita duplicados al reenviar desde el celular. */
    public record AnswerCommand(Long questionId, String answer, String clientId, String observedAt) { }

    public IncidentDossierView answer(Caller caller, Long id, List<AnswerCommand> answers) {
        if (answers == null || answers.isEmpty()) throw IntelligenceException.invalid("Envíe al menos una respuesta.");
        Incident incident = load(caller, id);
        synchronized (lock(id)) {
            incident = reload(incident);
            requireEditable(incident);
            Map<Long, IncidentQuestion> byId = questions.findByIncidentIdOrderByIdAsc(id).stream()
                    .collect(Collectors.toMap(IncidentQuestion::getId, q -> q));
            Instant now = clock.instant();
            for (AnswerCommand a : answers) {
                String clientId = cleanClientId(a.clientId());
                if (clientId != null && evidence.existsByIncidentIdAndClientId(id, clientId)) continue;
                IncidentQuestion q = byId.get(a.questionId());
                if (q == null) throw IntelligenceException.invalid("La pregunta " + a.questionId() + " no es de este incidente.");
                if (q.getStatus() == QuestionStatus.RESPONDIDA) continue;
                String normalized;
                try {
                    normalized = QuestionPlanner.normalizeAnswer(q.getAnswerType(), q.optionList(), a.answer());
                } catch (IllegalArgumentException e) {
                    throw IntelligenceException.invalid("Pregunta " + q.getId() + ": " + e.getMessage());
                }
                String code = incident.nextEvidenceCode();
                evidence.save(new IncidentEvidence(id, code, EvidenceKind.RESPUESTA, q.getFactKey(), q.getText() + " → " + normalized,
                        normalized, "Respuesta del personal", parseTime(a.observedAt(), now), clientId, caller.userId(), now));
                q.answer(code, caller.userId(), now);
                questions.save(q);
            }
            incident.startInvestigation(now);
            incidents.save(incident);
            return dossier(incident);
        }
    }

    /** Acción realizada o nota del personal (ACCION | NOTA). */
    public IncidentDossierView addEvidence(Caller caller, Long id, String kind, String description, String clientId, String observedAt) {
        EvidenceKind parsed;
        try {
            parsed = EvidenceKind.valueOf(String.valueOf(kind).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw IntelligenceException.invalid("El tipo debe ser ACCION o NOTA.");
        }
        if (parsed != EvidenceKind.ACCION && parsed != EvidenceKind.NOTA) throw IntelligenceException.invalid("El tipo debe ser ACCION o NOTA.");
        if (description == null || description.strip().length() < 3 || description.length() > 1000) {
            throw IntelligenceException.invalid("Describa la acción o nota (3 a 1000 caracteres).");
        }
        Incident incident = load(caller, id);
        synchronized (lock(id)) {
            incident = reload(incident);
            requireEditable(incident);
            String cleanId = cleanClientId(clientId);
            if (cleanId == null || !evidence.existsByIncidentIdAndClientId(id, cleanId)) {
                Instant now = clock.instant();
                String code = incident.nextEvidenceCode();
                evidence.save(new IncidentEvidence(id, code, parsed, null, description.strip(), null,
                        parsed == EvidenceKind.ACCION ? "Acción registrada por el personal" : "Nota del personal",
                        parseTime(observedAt, now), cleanId, caller.userId(), now));
                incident.startInvestigation(now);
                incidents.save(incident);
            }
            return dossier(incident);
        }
    }

    public IncidentDossierView analyze(Caller caller, Long id) {
        Incident incident = load(caller, id);
        synchronized (lock(id)) {
            incident = reload(incident);
            requireEditable(incident);
            refreshFacts(incident);
            incident = reload(incident);
            List<IncidentEvidence> ev = evidence.findByIncidentIdOrderByIdAsc(id);
            List<IncidentQuestion> qs = questions.findByIncidentIdOrderByIdAsc(id);
            List<String> unknowns = unknownFacts(incident, ev, qs);
            List<ProtocolFragment> fragments = protocols.search(searchText(incident, ev), 5);
            Map<String, ProtocolFragment> fragmentById = new LinkedHashMap<>();
            fragments.forEach(f -> fragmentById.put("F" + f.fragmentId(), f));

            AiResult<IncidentAnalysisOutput> result = ai.generate(new AiRequest(AiTask.INCIDENT_ANALYSIS,
                    analysisFacts(incident, ev, unknowns, fragmentById), caller.userId(), "INCIDENT", String.valueOf(id)),
                    IncidentAnalysisOutput.class);

            Map<String, Instant> times = new LinkedHashMap<>();
            ev.forEach(e -> times.put(e.getCode(), e.getObservedAt() != null ? e.getObservedAt() : e.getCreatedAt()));
            AnalysisRules.Analysis analysis;
            String generatedBy;
            if (result.isOk()) {
                IncidentAnalysisOutput out = result.value();
                analysis = AnalysisRules.sanitize(new AnalysisRules.Suggested(
                        out.hipotesis().stream().map(h -> new AnalysisRules.Hypothesis(h.enunciado(), h.evidencias(), h.contradicen(), h.confianza())).toList(),
                        out.contradicciones().stream().map(c -> new AnalysisRules.Contradiction(c.descripcion(), c.evidencias())).toList(),
                        out.desconocidos(),
                        out.cronologia().stream().map(t -> new AnalysisRules.TimelineItem(null, t.hecho(), t.evidencias())).toList(),
                        out.fuentes()), times,
                        fragmentById.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().citation())));
                if (analysis.timeline().isEmpty()) analysis = withTimeline(analysis, templateTimeline(ev));
                generatedBy = "IA";
            } else {
                analysis = new AnalysisRules.Analysis(List.of(), List.of(), List.of(), templateTimeline(ev), List.of());
                generatedBy = "PLANTILLA";
            }
            analysis = withUnknowns(analysis, unknowns);
            int version = (int) analyses.countByIncidentId(id) + 1;
            analyses.save(new IncidentAnalysis(id, version, generatedBy, Json.write(analysis), result.model(), result.promptVersion(),
                    result.interactionId(), result.isOk() ? null : result.message(), caller.userId(), clock.instant()));
            incident.startInvestigation(clock.instant());
            incidents.save(incident);
            return dossier(incident);
        }
    }

    public IncidentDossierView submit(Caller caller, Long id) {
        Incident incident = load(caller, id);
        synchronized (lock(id)) {
            incident = reload(incident);
            if (incident.getStatus() == IncidentStatus.REVISADO) throw IntelligenceException.conflict("El expediente ya fue revisado.");
            if (incident.getStatus() != IncidentStatus.EN_REVISION) {
                refreshFacts(incident);
                incident = reload(incident);
                incident.submit(caller.userId(), clock.instant());
                incidents.save(incident);
            }
            return dossier(incident);
        }
    }

    public IncidentDossierView review(Caller caller, Long id, String notes) {
        caller.requireSupervisor("revisar expedientes");
        Incident incident = load(caller, id);
        synchronized (lock(id)) {
            incident = reload(incident);
            if (incident.getStatus() == IncidentStatus.REVISADO) throw IntelligenceException.conflict("El expediente ya fue revisado.");
            if (incident.getStatus() != IncidentStatus.EN_REVISION) {
                throw IntelligenceException.conflict("Primero envíe el expediente a revisión.");
            }
            String clean = notes == null || notes.isBlank() ? null : notes.strip();
            if (clean != null && clean.length() > 1000) throw IntelligenceException.invalid("Las observaciones admiten hasta 1000 caracteres.");
            incident.review(caller.userId(), clean, clock.instant());
            incidents.save(incident);
            return dossier(incident);
        }
    }

    // ------------------------------------------------------------------ consultas

    public IncidentDossierView get(Caller caller, Long id) {
        return dossier(load(caller, id));
    }

    public List<IncidentSummaryView> list(Caller caller, String contenedor) {
        List<Incident> found;
        if (contenedor != null && !contenedor.isBlank()) {
            accessGuard.requireContainer(caller, contenedor.trim());
            found = incidents.findTop100ByContenedorOrderByCreatedAtDesc(contenedor.trim());
        } else if (caller.supervisor()) {
            found = incidents.findTop100ByOrderByCreatedAtDesc();
        } else {
            Set<String> mine = accessGuard.access(caller).containers();
            found = mine.isEmpty() ? List.of() : incidents.findTop100ByContenedorInOrderByCreatedAtDesc(mine);
        }
        return found.stream().map(IncidentService::summary).toList();
    }

    /** Banco fijo de preguntas, para que la app lo guarde y lo use como formulario básico sin conexión. */
    public List<Map<String, Object>> questionBank() {
        return Arrays.stream(FactKey.values()).map(k -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("factKey", k.key());
            m.put("text", k.question());
            m.put("answerType", k.answerType().name());
            m.put("options", k.options());
            m.put("causes", Arrays.stream(IncidentCause.values()).filter(k::appliesTo).map(Enum::name).toList());
            return m;
        }).toList();
    }

    // ------------------------------------------------------------------ hechos calculados

    private Incident openFromAlert(AlertData alert, String openedBy) {
        synchronized (openLock) {
            Optional<Incident> existing = incidents.findByAlertId(alert.id());
            if (existing.isPresent()) return existing.get();
            ContainerRangeData range = monitoring.range(alert.contenedor());
            Incident incident = incidents.save(new Incident(alert.contenedor(), alert.id(), alert.type(), causeOf(alert, range),
                    alert.startedAt(), alert.resolvedAt(), range.minTemp(), range.maxTemp(), range.profileName(),
                    openedBy, clock.instant()));
            synchronized (lock(incident.getId())) {
                refreshFacts(incident);
            }
            LOGGER.info("Incidente {} abierto para la alerta {} del termo {}", incident.getId(), alert.id(), alert.contenedor());
            return reload(incident);
        }
    }

    static IncidentCause causeOf(AlertData alert, ContainerRangeData range) {
        return switch (alert.type()) {
            case "SENSOR_OFFLINE", "INVALID_READING" -> IncidentCause.SIN_DATOS;
            case "OUT_OF_RANGE" -> {
                Double t = alert.triggerValue();
                if (t != null && t < range.minTemp()) yield IncidentCause.FRIO;
                if (t != null && t > range.maxTemp()) yield IncidentCause.CALOR;
                if (alert.maxValue() != null && alert.maxValue() > range.maxTemp()) yield IncidentCause.CALOR;
                if (alert.minValue() != null && alert.minValue() < range.minTemp()) yield IncidentCause.FRIO;
                yield IncidentCause.OTRO;
            }
            default -> IncidentCause.OTRO;
        };
    }

    /** Recalcula los hechos y actualiza las evidencias del sistema. No hace nada si el expediente ya está en revisión. */
    private void refreshFacts(Incident incident) {
        if (incident.isLocked()) return;
        Instant now = clock.instant();
        boolean ongoing = incident.getEndedAt() == null;
        Instant end = ongoing ? now : incident.getEndedAt();
        Instant to = end.plus(contextAfter).isAfter(now) ? now : end.plus(contextAfter);
        List<ReadingPoint> readings = monitoring.readings(incident.getContenedor(), incident.getStartedAt().minus(contextBefore), to)
                .stream().map(r -> new ReadingPoint(r.temperatura(), r.at())).toList();
        List<IncidentFacts.LotWindow> lots = monitoring.lotsPresent(incident.getContenedor(), incident.getStartedAt(), end).stream()
                .map(l -> new IncidentFacts.LotWindow(l.lotId(), l.vaccine(), l.lotNumber(), l.expiryDate(), l.registeredAt(),
                        l.closedAt(), l.minTemp(), l.maxTemp(), l.freezeSensitive(), l.heatSensitive()))
                .toList();
        IncidentFacts facts = IncidentFactsCalculator.compute(readings, incident.getRangeMin(), incident.getRangeMax(),
                incident.getStartedAt(), end, ongoing, incident.getCause(), lots, gapSeconds);

        upsert(incident, "sensor.resumen", EvidenceKind.SENSOR, summaryStatement(facts), null,
                facts.maxAt() != null ? facts.maxAt() : incident.getStartedAt(), "Lecturas guardadas del sensor");
        upsert(incident, "sensor.fuera_de_rango", EvidenceKind.SENSOR, String.format(IntelligenceTexts.ES,
                        "Tiempo con lecturas fuera del rango %s – %s °C: %.1f min (calculado por el sistema; cada intervalo cuenta como máximo %d s).",
                        IntelligenceTexts.temp(facts.rangeMin()), IntelligenceTexts.temp(facts.rangeMax()), facts.minutesOutOfRange(), gapSeconds),
                String.valueOf(facts.minutesOutOfRange()), facts.firstOutAt() != null ? facts.firstOutAt() : incident.getStartedAt(),
                "Lecturas guardadas del sensor");
        upsert(incident, "sensor.vacios", EvidenceKind.SENSOR, gapsStatement(facts), String.valueOf(facts.gaps().size()),
                facts.gaps().isEmpty() ? incident.getStartedAt() : facts.gaps().getFirst().from(), "Lecturas guardadas del sensor");
        if (facts.lastBefore() != null) {
            upsert(incident, "sensor.antes", EvidenceKind.SENSOR, String.format(IntelligenceTexts.ES,
                            "Antes del inicio, a las %s, la temperatura era %s °C.", IntelligenceTexts.time(facts.lastBefore().at(), zone),
                            IntelligenceTexts.temp(facts.lastBefore().temperature())),
                    String.valueOf(facts.lastBefore().temperature()), facts.lastBefore().at(), "Lecturas guardadas del sensor");
        }
        if (facts.firstAfter() != null) {
            upsert(incident, "sensor.despues", EvidenceKind.SENSOR, String.format(IntelligenceTexts.ES,
                            "Después del fin, a las %s, la temperatura era %s °C.", IntelligenceTexts.time(facts.firstAfter().at(), zone),
                            IntelligenceTexts.temp(facts.firstAfter().temperature())),
                    String.valueOf(facts.firstAfter().temperature()), facts.firstAfter().at(), "Lecturas guardadas del sensor");
        }
        if (incident.getAlertId() != null) {
            monitoring.alert(incident.getAlertId()).ifPresent(alert -> upsert(incident, "alerta." + alert.id(), EvidenceKind.ALERTA,
                    alertStatement(alert), alert.status(), alert.startedAt(), "Alerta " + alert.id()));
        }
        for (IncidentFacts.LotExposure lot : facts.lots()) {
            upsert(incident, "lote." + lot.lotId(), EvidenceKind.LOTE, lotStatement(lot, incident.getCause()),
                    lot.lotRangeExceeded() ? "rango_superado" : "presente", lot.registeredAt(), "Lote " + lot.lotId());
        }
        incident.updateFacts(facts.min(), facts.max(), facts.minutesOutOfRange(), facts.gaps().size(), facts.lots().size(),
                Json.write(facts), now);
        incidents.save(incident);
    }

    private void upsert(Incident incident, String factKey, EvidenceKind kind, String statement, String value, Instant observedAt,
                        String source) {
        Instant now = clock.instant();
        Optional<IncidentEvidence> existing = evidence.findFirstByIncidentIdAndFactKey(incident.getId(), factKey);
        if (existing.isPresent()) {
            existing.get().refresh(statement, value, observedAt, now);
            evidence.save(existing.get());
        } else {
            String code = incident.nextEvidenceCode();
            incidents.save(incident);
            evidence.save(new IncidentEvidence(incident.getId(), code, kind, factKey, statement, value, source, observedAt,
                    null, Caller.SYSTEM, now));
        }
    }

    private String summaryStatement(IncidentFacts f) {
        String period = f.ongoing()
                ? "Desde las " + IntelligenceTexts.dateTime(f.startedAt(), zone) + " (alerta aún abierta)"
                : "Entre las " + IntelligenceTexts.dateTime(f.startedAt(), zone) + " y las " + IntelligenceTexts.dateTime(f.endedAt(), zone);
        if (f.points() == 0) return period + " no hay lecturas guardadas.";
        return String.format(IntelligenceTexts.ES, "%s se guardaron %d lecturas: mínima %s °C (%s), máxima %s °C (%s), promedio %s °C. Rango del termo: %s – %s °C.",
                period, f.points(), IntelligenceTexts.temp(f.min()), IntelligenceTexts.time(f.minAt(), zone),
                IntelligenceTexts.temp(f.max()), IntelligenceTexts.time(f.maxAt(), zone), IntelligenceTexts.temp(f.avg()),
                IntelligenceTexts.temp(f.rangeMin()), IntelligenceTexts.temp(f.rangeMax()));
    }

    private String gapsStatement(IncidentFacts f) {
        if (f.gaps().isEmpty()) return "Sin vacíos de medición mayores a " + f.gapThresholdSeconds() + " s.";
        IncidentFacts.Gap longest = f.gaps().stream().max(Comparator.comparingLong(IncidentFacts.Gap::seconds)).orElseThrow();
        return String.format(IntelligenceTexts.ES, "%d vacío(s) de medición mayores a %d s; el más largo: %.1f min (de %s a %s). "
                        + "Lo que pasó en esos intervalos es desconocido.",
                f.gaps().size(), f.gapThresholdSeconds(), longest.seconds() / 60.0, IntelligenceTexts.time(longest.from(), zone),
                IntelligenceTexts.time(longest.to(), zone));
    }

    private String alertStatement(AlertData a) {
        String text = String.format(IntelligenceTexts.ES, "Alerta %s (%s) abierta a las %s: %s", a.type(), a.severity(),
                IntelligenceTexts.dateTime(a.startedAt(), zone), a.title());
        if ("OUT_OF_RANGE".equals(a.type())) {
            text += " (la alerta se abre tras varias lecturas seguidas fuera de rango: la temperatura pudo salir del rango unos minutos antes)";
        }
        if (a.resolvedAt() != null) {
            text += ". Se cerró a las " + IntelligenceTexts.dateTime(a.resolvedAt(), zone)
                    + (a.resolutionMessage() == null ? "." : ": " + a.resolutionMessage());
        }
        return text;
    }

    private String lotStatement(IncidentFacts.LotExposure lot, IncidentCause cause) {
        StringBuilder sb = new StringBuilder(String.format(IntelligenceTexts.ES, "Lote %s (%s, vence %s) estaba en el termo durante el incidente (ingresó el %s%s).",
                lot.lotNumber(), lot.vaccine(), lot.expiryDate() == null ? "—" : lot.expiryDate(),
                IntelligenceTexts.dateTime(lot.registeredAt(), zone),
                lot.closedAt() == null ? "" : "; salió el " + IntelligenceTexts.dateTime(lot.closedAt(), zone)));
        if (lot.lotRangeExceeded()) {
            sb.append(String.format(IntelligenceTexts.ES, " La temperatura salió del rango de conservación de su vacuna (%s – %s °C).",
                    IntelligenceTexts.temp(lot.lotMin()), IntelligenceTexts.temp(lot.lotMax())));
        }
        if (lot.sensitiveToCause()) {
            sb.append(cause == IncidentCause.FRIO ? " La vacuna es sensible a la congelación." : " La vacuna es sensible al calor.");
        }
        sb.append(" Potencialmente expuesto: requiere evaluación según protocolo.");
        return sb.toString();
    }

    // ------------------------------------------------------------------ hechos para la IA

    private Map<String, Object> baseFacts(Incident incident, List<IncidentEvidence> ev) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("termo", incident.getContenedor());
        m.put("tipoDeAlerta", incident.getAlertType());
        m.put("causaCalculada", incident.getCause().name());
        m.put("rangoDelTermo", Map.of("minimo", incident.getRangeMin(), "maximo", incident.getRangeMax()));
        m.put("inicio", IntelligenceTexts.dateTime(incident.getStartedAt(), zone));
        m.put("fin", incident.getEndedAt() == null ? "alerta aún abierta" : IntelligenceTexts.dateTime(incident.getEndedAt(), zone));
        m.put("evidencias", ev.stream().map(e -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("codigo", e.getCode());
            item.put("tipo", e.getKind().name());
            item.put("enunciado", e.getStatement());
            item.put("momento", IntelligenceTexts.dateTime(e.getObservedAt() != null ? e.getObservedAt() : e.getCreatedAt(), zone));
            return item;
        }).toList());
        return m;
    }

    private Map<String, Object> questionFacts(Incident incident, List<IncidentEvidence> ev, List<IncidentQuestion> asked,
                                              Set<FactKey> used, int limit) {
        Map<String, Object> m = baseFacts(incident, ev);
        m.put("preguntasYaHechas", asked.stream().map(q -> Map.of("factKey", q.getFactKey(), "texto", q.getText(),
                "estado", q.getStatus().name())).toList());
        m.put("datosQueSePuedenPreguntar", Arrays.stream(FactKey.values()).filter(k -> !used.contains(k))
                .map(k -> Map.of("factKey", k.key(), "preguntaSugerida", k.question(), "tipoRespuesta", k.answerType().name(),
                        "opciones", k.options())).toList());
        m.put("maximoDePreguntasEnEsteTurno", limit);
        return m;
    }

    private Map<String, Object> analysisFacts(Incident incident, List<IncidentEvidence> ev, List<String> unknowns,
                                              Map<String, ProtocolFragment> fragments) {
        Map<String, Object> m = baseFacts(incident, ev);
        m.put("datosDesconocidos", unknowns);
        m.put("fragmentosDeProtocolo", fragments.entrySet().stream().map(e -> Map.of("id", e.getKey(),
                "cita", e.getValue().citation(), "texto", e.getValue().text())).toList());
        return m;
    }

    private List<String> unknownFacts(Incident incident, List<IncidentEvidence> ev, List<IncidentQuestion> qs) {
        Map<String, String> answers = ev.stream().filter(e -> e.getKind() == EvidenceKind.RESPUESTA && e.getFactKey() != null)
                .collect(Collectors.toMap(IncidentEvidence::getFactKey, e -> String.valueOf(e.getValue()), (a, b) -> b));
        boolean actionsRecorded = ev.stream().anyMatch(e -> e.getKind() == EvidenceKind.ACCION);
        List<String> unknowns = new ArrayList<>();
        for (FactKey key : FactKey.values()) {
            if (key == FactKey.OTRO || !key.appliesTo(incident.getCause())) continue;
            if (key == FactKey.ACCIONES_TOMADAS && actionsRecorded) continue;
            String answer = answers.get(key.key());
            if (answer == null || QuestionPlanner.isUnknown(answer)) unknowns.add("Desconocido: " + key.question());
        }
        if (incident.getGapCount() != null && incident.getGapCount() > 0) {
            unknowns.add("Desconocido: la temperatura durante los vacíos de medición.");
        }
        if (qs.stream().anyMatch(q -> q.getStatus() == QuestionStatus.PENDIENTE)) {
            unknowns.add("Hay preguntas sin responder.");
        }
        return unknowns;
    }

    private static String searchText(Incident incident, List<IncidentEvidence> ev) {
        StringBuilder sb = new StringBuilder("cadena de frío termo vacunas excursión temperatura ");
        sb.append(switch (incident.getCause()) {
            case CALOR -> "calor calentamiento exposición sol paquetes fríos ";
            case FRIO -> "congelación frío paquetes acondicionamiento contacto ";
            case SIN_DATOS -> "sensor registro monitoreo falla ";
            case OTRO -> "";
        });
        ev.stream().filter(e -> e.getKind() == EvidenceKind.RESPUESTA || e.getKind() == EvidenceKind.ACCION)
                .forEach(e -> sb.append(e.getStatement()).append(' '));
        return sb.toString();
    }

    private static List<AnalysisRules.TimelineItem> templateTimeline(List<IncidentEvidence> ev) {
        return ev.stream()
                .sorted(Comparator.comparing((IncidentEvidence e) -> e.getObservedAt() != null ? e.getObservedAt() : e.getCreatedAt()))
                .map(e -> new AnalysisRules.TimelineItem(e.getObservedAt() != null ? e.getObservedAt() : e.getCreatedAt(),
                        e.getStatement(), List.of(e.getCode())))
                .limit(AnalysisRules.MAX_TIMELINE)
                .toList();
    }

    private static AnalysisRules.Analysis withTimeline(AnalysisRules.Analysis a, List<AnalysisRules.TimelineItem> timeline) {
        return new AnalysisRules.Analysis(a.hypotheses(), a.contradictions(), a.unknowns(), timeline, a.sources());
    }

    private static AnalysisRules.Analysis withUnknowns(AnalysisRules.Analysis a, List<String> computed) {
        List<String> merged = new ArrayList<>(computed);
        a.unknowns().stream().filter(u -> !merged.contains(u)).forEach(merged::add);
        return new AnalysisRules.Analysis(a.hypotheses(), a.contradictions(),
                merged.size() > AnalysisRules.MAX_UNKNOWNS + 6 ? merged.subList(0, AnalysisRules.MAX_UNKNOWNS + 6) : merged,
                a.timeline(), a.sources());
    }

    // ------------------------------------------------------------------ vistas

    private IncidentDossierView dossier(Incident incident) {
        IncidentFacts facts = Json.readOr(incident.getFactsJson(), new TypeReference<IncidentFacts>() { }, null);
        List<EvidenceView> ev = evidence.findByIncidentIdOrderByIdAsc(incident.getId()).stream()
                .map(e -> new EvidenceView(e.getCode(), e.getKind().name(), e.getFactKey(), e.getStatement(), e.getValue(), e.getSource(),
                        e.getObservedAt(), e.getCreatedBy(), e.getCreatedAt()))
                .toList();
        List<QuestionView> qs = questions.findByIncidentIdOrderByIdAsc(incident.getId()).stream().map(IncidentService::questionView).toList();
        AnalysisView analysis = analyses.findFirstByIncidentIdOrderByVersionDesc(incident.getId()).map(a -> {
            AnalysisRules.Analysis content = Json.readOr(a.getContentJson(), new TypeReference<AnalysisRules.Analysis>() { },
                    new AnalysisRules.Analysis(List.of(), List.of(), List.of(), List.of(), List.of()));
            return new AnalysisView(a.getVersion(), a.getGeneratedBy(),
                    content.hypotheses().stream().map(h -> new HypothesisView(h.statement(), h.supporting(), h.contradicting(),
                            h.confidence(), "NO_CONFIRMADA")).toList(),
                    content.contradictions(), content.unknowns(), content.timeline(), content.sources(), a.getModel(),
                    a.getPromptVersion(), a.getAiMessage(), a.getCreatedAt());
        }).orElse(null);
        ReviewView review = new ReviewView(incident.getSubmittedBy(), incident.getSubmittedAt(), incident.getReviewedBy(),
                incident.getReviewedAt(), incident.getReviewNotes(),
                incident.getClosingReason() == null ? null : incident.getClosingReason().name());
        return new IncidentDossierView(summary(incident), incident.getRangeMin(), incident.getRangeMax(), incident.getProfileName(),
                facts, ev, qs, analysis, review, maxQuestions, IntelligenceTexts.INCIDENT_DISCLAIMER);
    }

    private QuestionTurnView turn(Incident incident, List<IncidentQuestion> list, boolean finished, String reason,
                                  String generatedBy, String aiMessage) {
        int asked = incident.getQuestionsAsked() == null ? 0 : incident.getQuestionsAsked();
        return new QuestionTurnView(incident.getId(), list.stream().map(IncidentService::questionView).toList(), finished, reason,
                generatedBy, aiMessage, asked, maxQuestions);
    }

    private static QuestionView questionView(IncidentQuestion q) {
        return new QuestionView(q.getId(), q.getFactKey(), q.getText(), q.getAnswerType().name(), q.optionList(), q.getReason(),
                q.getOrigin().name(), q.getStatus().name(), q.getEvidenceCode(), q.getCreatedAt(), q.getAnsweredAt());
    }

    private static IncidentSummaryView summary(Incident i) {
        return new IncidentSummaryView(i.getId(), i.getContenedor(), i.getAlertId(), i.getAlertType(), i.getCause().name(),
                i.getStatus().name(), i.getStartedAt(), i.getEndedAt(), i.getMinTemp(), i.getMaxTemp(), i.getMinutesOutOfRange(),
                i.getExposedLots(), i.getQuestionsAsked(), i.getCreatedAt(), i.getReviewedAt());
    }

    // ------------------------------------------------------------------ utilidades

    private Incident load(Caller caller, Long id) {
        if (id == null) throw IntelligenceException.invalid("Indique el incidente.");
        Incident incident = incidents.findById(id).orElseThrow(() -> IntelligenceException.notFound("El incidente " + id + " no existe."));
        accessGuard.requireContainer(caller, incident.getContenedor());
        return incident;
    }

    private Incident reload(Incident incident) {
        return incidents.findById(incident.getId()).orElse(incident);
    }

    private static void requireEditable(Incident incident) {
        if (incident.isLocked()) {
            throw IntelligenceException.conflict("El expediente está " + incident.getStatus().name().replace('_', ' ').toLowerCase(Locale.ROOT)
                    + ": ya no se puede modificar.");
        }
    }

    private Object lock(Long id) {
        return locks.computeIfAbsent(id, k -> new Object());
    }

    private static String cleanClientId(String clientId) {
        if (clientId == null || clientId.isBlank()) return null;
        String c = clientId.strip();
        if (c.length() > 64) throw IntelligenceException.invalid("clientId admite hasta 64 caracteres.");
        return c;
    }

    private static Instant parseTime(String value, Instant fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            Instant at = Instant.parse(value.strip());
            return at.isAfter(fallback.plusSeconds(300)) ? fallback : at;
        } catch (DateTimeParseException e) {
            throw IntelligenceException.invalid("observedAt debe ser ISO-8601 UTC, p. ej. 2026-12-02T14:05:00Z.");
        }
    }
}
