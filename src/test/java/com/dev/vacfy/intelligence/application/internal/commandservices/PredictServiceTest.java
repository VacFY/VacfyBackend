package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiGateway;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiResult;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs.PredictExplanationOutput;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.PredictSettings;
import com.dev.vacfy.intelligence.domain.model.views.PredictionViews.ExplanationView;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProcedureView;
import com.dev.vacfy.intelligence.domain.services.ForecastAdvisoryPolicy;
import com.dev.vacfy.intelligence.domain.services.PredictiveEngine;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.ForecastEventRepository;
import com.dev.vacfy.monitoring.interfaces.acl.AlertChangedEvent;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.ContainerRangeData;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import com.dev.vacfy.monitoring.interfaces.acl.TelemetryAcceptedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PredictServiceTest {
    private final MonitoringContextFacade monitoring = mock(MonitoringContextFacade.class);
    private final ProtocolService protocols = mock(ProtocolService.class);
    private final AiGateway ai = mock(AiGateway.class);
    private final ForecastEventRepository events = mock(ForecastEventRepository.class);
    private final AccessGuard accessGuard = mock(AccessGuard.class);
    private PredictService service;

    @BeforeEach
    void setUp() {
        when(monitoring.range("001")).thenReturn(new ContainerRangeData("PAI estándar 2–8 °C", 2, 8, true, false));
        when(monitoring.containerExists("001")).thenReturn(true);
        when(monitoring.hasOpenForecastAdvisory("001")).thenReturn(false);
        when(monitoring.openForecastAdvisory(anyString(), anyString(), anyString(), any())).thenReturn(true);
        when(monitoring.resolveForecastAdvisory(anyString(), anyString())).thenReturn(true);
        when(protocols.procedure(anyString())).thenReturn(Optional.of(new ProcedureView("PRE-CALOR", 1, "BORRADOR", false,
                "Calentamiento", "Proteja el termo del sol. Revise los paquetes fríos.")));
        service = new PredictService(monitoring, new PredictiveEngine(PredictSettings.defaults()), new ForecastAdvisoryPolicy(3, 3),
                protocols, ai, events, accessGuard, 20);
    }

    @Test
    void preventiveAdvisoryOpensBeforeTheTemperatureLeavesTheRange() {
        Instant start = Instant.parse("2026-12-02T14:00:00Z");
        AtomicReference<Double> temperatureWhenOpened = new AtomicReference<>();
        double temperature = 4.5;
        for (int i = 0; i <= 15 * 12; i++) { // 15 min, una lectura cada 5 s, +0,17 °C/min
            temperature = 4.5 + 0.17 * i * 5 / 60.0;
            service.onTelemetry(new TelemetryAcceptedEvent("001", temperature, null, start.plusSeconds(i * 5L)));
            if (temperatureWhenOpened.get() == null && mockingDetails(monitoring).getInvocations().stream()
                    .anyMatch(inv -> inv.getMethod().getName().equals("openForecastAdvisory"))) {
                temperatureWhenOpened.set(temperature);
            }
        }
        verify(monitoring, times(1)).openForecastAdvisory(eq("001"), contains("001"), contains("Pronóstico"), any());
        assertNotNull(temperatureWhenOpened.get());
        assertTrue(temperatureWhenOpened.get() < 8.0, "se abrió a " + temperatureWhenOpened.get() + " °C");
        assertTrue(temperature < 8.0);

        service.onAlert(new AlertChangedEvent(9L, "001", "OUT_OF_RANGE", "CRITICAL", "ACTIVE", AlertChangedEvent.OPENED,
                start.plusSeconds(1300), null));
        verify(monitoring).resolveForecastAdvisory(eq("001"), contains("fuera de rango"));
    }

    @Test
    void explanationWorksWithoutAi() {
        Instant now = Instant.now();
        for (int i = 0; i < 30; i++) {
            service.onTelemetry(new TelemetryAcceptedEvent("001", 5.0 + 0.1 * i, null, now.minusSeconds((29 - i) * 20L)));
        }
        when(ai.generate(any(), eq(PredictExplanationOutput.class)))
                .thenReturn(AiResult.failed(AiResult.Status.DISABLED, "predict-explain@v1", null, "La IA no está configurada en el servidor."));
        ExplanationView view = service.explain(new Caller("u1", false), "001");
        assertEquals("PLANTILLA", view.generatedBy());
        assertEquals(List.of("Proteja el termo del sol.", "Revise los paquetes fríos."), view.steps());
        assertEquals("La IA no está configurada en el servidor.", view.aiMessage());
        assertTrue(view.disclaimer().contains("No decide"));
    }

    @Test
    void explanationUsesTheAiWhenAvailable() {
        Instant now = Instant.now();
        for (int i = 0; i < 30; i++) {
            service.onTelemetry(new TelemetryAcceptedEvent("001", 5.0, null, now.minusSeconds((29 - i) * 20L)));
        }
        when(ai.generate(any(), eq(PredictExplanationOutput.class))).thenReturn(new AiResult<>(AiResult.Status.OK,
                new PredictExplanationOutput("Temperatura estable.", List.of("Mantenga el termo cerrado."), false),
                "claude-opus-5-5", "predict-explain@v1", 1L, null));
        ExplanationView view = service.explain(new Caller("u1", false), "001");
        assertEquals("IA", view.generatedBy());
        assertEquals("claude-opus-5-5", view.model());
        service.explain(new Caller("u1", false), "001");
        verify(ai, times(1)).generate(any(), any()); // la segunda vez usa la explicación guardada
    }
}
