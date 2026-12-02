package com.dev.vacfy.intelligence;

import com.dev.vacfy.intelligence.application.internal.commandservices.*;
import com.dev.vacfy.intelligence.domain.model.aggregates.*;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.intelligence.domain.model.valueobjects.FactKey;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.PredictSettings;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.*;
import com.dev.vacfy.intelligence.domain.model.views.IncidentViews.QuestionTurnView;
import com.dev.vacfy.intelligence.domain.model.views.PredictionViews.ExplanationView;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProcedureView;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProtocolFragment;
import com.dev.vacfy.intelligence.domain.model.views.ReportViews.ReportView;
import com.dev.vacfy.intelligence.domain.services.ForecastAdvisoryPolicy;
import com.dev.vacfy.intelligence.domain.services.PredictiveEngine;
import com.dev.vacfy.intelligence.infrastructure.ai.AiProperties;
import com.dev.vacfy.intelligence.infrastructure.ai.ClaudeAiGateway;
import com.dev.vacfy.intelligence.infrastructure.ai.PromptCatalog;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.*;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.*;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import com.dev.vacfy.monitoring.interfaces.acl.TelemetryAcceptedEvent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Prueba REAL contra Claude: una llamada por tarea (explicación, preguntas, análisis e informe), con los servicios
 * reales y datos de ejemplo. Gasta dinero (≈ US$ 0,15 con Claude Opus 5.5), por eso solo corre si se pide:
 *
 * <pre>AI_LIVE_TEST=true AI_API_KEY=… ./mvnw test -Dtest=IntelligenceLiveSmokeTest</pre>
 *
 * Al final imprime los tokens y el costo de cada llamada.
 */
@EnabledIfEnvironmentVariable(named = "AI_LIVE_TEST", matches = "true")
class IntelligenceLiveSmokeTest {
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final List<AiInteraction> CALLS = Collections.synchronizedList(new ArrayList<>());
    private static ClaudeAiGateway gateway;
    private static AiProperties props;

    @BeforeAll
    static void gateway() {
        props = new AiProperties("anthropic", System.getenv("AI_API_KEY"),
                Optional.ofNullable(System.getenv("AI_MODEL")).orElse("claude-opus-5-5"), Duration.ofSeconds(60), 1, 0, true, 0, 4.0, 20.0);
        assertTrue(props.enabled(), "Falta AI_API_KEY");
        AiInteractionRepository repo = mock(AiInteractionRepository.class);
        when(repo.save(any())).thenAnswer(inv -> {
            AiInteraction i = inv.getArgument(0);
            if (!CALLS.contains(i)) CALLS.add(i);
            return i;
        });
        gateway = new ClaudeAiGateway(props, new PromptCatalog(), repo, Clock.systemUTC());
    }

    @AfterAll
    static void cost() {
        double total = 0;
        System.out.println("\n=== Llamadas reales a Claude ===");
        for (AiInteraction i : CALLS) {
            long in = i.getInputTokens() == null ? 0 : i.getInputTokens();
            long out = i.getOutputTokens() == null ? 0 : i.getOutputTokens();
            double cost = props.costUsd(in, out);
            total += cost;
            System.out.printf(Locale.ROOT, "%-20s %-15s modelo=%s entrada=%d salida=%d %dms US$ %.4f %s%n", i.getTask(), i.getStatus(),
                    i.getModel(), in, out, i.getLatencyMs() == null ? 0 : i.getLatencyMs(), cost, i.getError() == null ? "" : i.getError());
        }
        System.out.printf(Locale.ROOT, "TOTAL US$ %.4f%n", total);
    }

    private static MonitoringContextFacade monitoring(Instant start) {
        MonitoringContextFacade m = mock(MonitoringContextFacade.class);
        when(m.range("001")).thenReturn(new ContainerRangeData("PAI estándar 2–8 °C", 2, 8, true, false));
        when(m.containerExists("001")).thenReturn(true);
        List<ReadingData> readings = new ArrayList<>();
        for (int s = -1800; s <= 2700; s += 30) {
            double t = s < 0 ? 5.5 : s < 900 ? 5.5 + s / 150.0 : s < 1500 ? 10.0 : 6.0;
            readings.add(new ReadingData(Math.round(t * 10) / 10.0, null, start.plusSeconds(s)));
        }
        when(m.readings(eq("001"), any(), any())).thenReturn(readings);
        when(m.lotsPresent(eq("001"), any(), any())).thenReturn(List.of(
                new LotData(4L, "Pentavalente", "AB1234", "2027-12-31", "ACTIVE", start.minusSeconds(86400), null, null, 2.0, 8.0, true, false),
                new LotData(7L, "Rotavirus", "RT88", "2027-05-31", "ACTIVE", start.minusSeconds(7200), null, null, 2.0, 8.0, false, true)));
        AlertData alert = new AlertData(42L, "001", "OUT_OF_RANGE", "CRITICAL", "RESOLVED", "Riesgo por calor en termo 001",
                "10,0 °C: riesgo por calor para Rotavirus (lote RT88).", 8.3, 8.3, 10.0, start.plusSeconds(600), start.plusSeconds(1560),
                "Temperatura de vuelta en rango: 6,0 °C.");
        when(m.alert(42L)).thenReturn(Optional.of(alert));
        when(m.alerts(eq("001"), any(), any())).thenReturn(List.of(alert));
        return m;
    }

    @Test
    void predictExplanation() {
        MonitoringContextFacade m = monitoring(Instant.now());
        ProtocolService protocols = mock(ProtocolService.class);
        when(protocols.procedure(anyString())).thenReturn(Optional.of(new ProcedureView("PRE-CALOR", 1, "BORRADOR", false,
                "Calentamiento", "Proteja el termo del sol, verifique que quede bien cerrado y revise los paquetes fríos. "
                + "Si la temperatura sigue subiendo, muévalo a un lugar fresco.")));
        PredictService service = new PredictService(m, new PredictiveEngine(PredictSettings.defaults()), new ForecastAdvisoryPolicy(3, 3),
                protocols, gateway, mock(ForecastEventRepository.class), mock(AccessGuard.class), 20);
        Instant now = Instant.now();
        for (int i = 0; i <= 180; i++) {
            service.onTelemetry(new TelemetryAcceptedEvent("001", 4.5 + 0.17 * i * 5 / 60.0, null, now.minusSeconds((180 - i) * 5L)));
        }
        ExplanationView view = service.explain(new Caller("smoke", false), "001");
        System.out.println("\n[predict] " + view.generatedBy() + " · " + view.summary() + "\n  pasos: " + view.steps()
                + (view.aiMessage() == null ? "" : "\n  aiMessage: " + view.aiMessage()));
        assertEquals("IA", view.generatedBy(), view.aiMessage());
    }

    @Test
    void incidentQuestionsAndAnalysis() {
        Instant start = Instant.now().minus(Duration.ofHours(3)).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        MonitoringContextFacade m = monitoring(start);
        IncidentRepository incidents = mock(IncidentRepository.class);
        IncidentEvidenceRepository evidence = mock(IncidentEvidenceRepository.class);
        IncidentQuestionRepository questions = mock(IncidentQuestionRepository.class);
        IncidentAnalysisRepository analyses = mock(IncidentAnalysisRepository.class);
        ProtocolService protocols = mock(ProtocolService.class);
        when(protocols.search(anyString(), anyInt())).thenReturn(List.of(new ProtocolFragment(12L, "NTS-CADENA-FRIO", 1,
                "Cadena de frío", "Termos", "Documento de prueba", "Mantenga el termo a la sombra y ábralo solo lo necesario. "
                + "Ante una excursión, registre la hora, la temperatura máxima y las acciones, y comunique al responsable.")));

        Incident incident = new Incident("001", 42L, "OUT_OF_RANGE", IncidentCause.CALOR, start.plusSeconds(600), start.plusSeconds(1560),
                2, 8, "PAI", "SISTEMA", start);
        ReflectionTestUtils.setField(incident, "id", 1L);
        when(incidents.findById(1L)).thenReturn(Optional.of(incident));
        when(incidents.save(any())).thenAnswer(inv -> inv.getArgument(0));

        List<IncidentEvidence> stored = new ArrayList<>();
        when(evidence.findFirstByIncidentIdAndFactKey(anyLong(), anyString()))
                .thenAnswer(inv -> stored.stream().filter(e -> inv.getArgument(1).equals(e.getFactKey())).findFirst());
        when(evidence.save(any())).thenAnswer(inv -> {
            IncidentEvidence e = inv.getArgument(0);
            if (!stored.contains(e)) stored.add(e);
            return e;
        });
        when(evidence.findByIncidentIdOrderByIdAsc(1L)).thenAnswer(inv -> List.copyOf(stored));

        List<IncidentQuestion> asked = new ArrayList<>();
        when(questions.findByIncidentIdOrderByIdAsc(1L)).thenAnswer(inv -> List.copyOf(asked));
        when(questions.save(any())).thenAnswer(inv -> {
            IncidentQuestion q = inv.getArgument(0);
            if (!asked.contains(q)) asked.add(q);
            return q;
        });
        when(analyses.findFirstByIncidentIdOrderByVersionDesc(1L)).thenReturn(Optional.empty());

        IncidentService service = new IncidentService(m, mock(AccessGuard.class), gateway, protocols, incidents, evidence, questions,
                analyses, LIMA, 8, 30, 15, 90);
        // Hechos calculados por código + una respuesta y una acción del personal
        service.submit(new Caller("smoke", false), 1L); // calcula los hechos…
        ReflectionTestUtils.setField(incident, "status", IncidentStatus.EN_INVESTIGACION); // …y lo reabre para la prueba
        IncidentQuestion q = new IncidentQuestion(1L, FactKey.TERMO_ABIERTO.key(), FactKey.TERMO_ABIERTO.question(), AnswerType.SI_NO,
                null, null, QuestionOrigin.BANCO, start);
        ReflectionTestUtils.setField(q, "id", 99L);
        asked.add(q);
        service.answer(new Caller("smoke", false), 1L, List.of(new IncidentService.AnswerCommand(99L, "Sí", "c1", start.plusSeconds(480).toString())));
        service.addEvidence(new Caller("smoke", false), 1L, "ACCION", "Moví el termo a la sombra y cambié los paquetes fríos.", "c2",
                start.plusSeconds(1200).toString());

        QuestionTurnView turn = service.nextQuestions(new Caller("smoke", false), 1L);
        System.out.println("\n[preguntas] " + turn.generatedBy() + (turn.aiMessage() == null ? "" : " · " + turn.aiMessage()));
        turn.questions().forEach(x -> System.out.println("  - [" + x.factKey() + "/" + x.answerType() + "] " + x.text() + "  (" + x.reason() + ")"));
        assertEquals("IA", turn.generatedBy(), turn.aiMessage());

        service.analyze(new Caller("smoke", false), 1L);
        ArgumentCaptor<IncidentAnalysis> captor = ArgumentCaptor.forClass(IncidentAnalysis.class);
        verify(analyses).save(captor.capture());
        IncidentAnalysis analysis = captor.getValue();
        System.out.println("\n[análisis] " + analysis.getGeneratedBy() + (analysis.getAiMessage() == null ? "" : " · " + analysis.getAiMessage())
                + "\n  evidencias: " + stored.stream().map(e -> e.getCode() + " " + e.getKind()).toList()
                + "\n  " + analysis.getContentJson());
        assertEquals("IA", analysis.getGeneratedBy(), analysis.getAiMessage());
        assertTrue(analysis.getContentJson().contains("hypotheses"));
    }

    @Test
    void reportNarrative() {
        Instant start = Instant.now().minus(Duration.ofHours(9)).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        MonitoringContextFacade m = monitoring(start.plusSeconds(3600));
        ReportRepository reports = mock(ReportRepository.class);
        ReportVersionRepository versions = mock(ReportVersionRepository.class);
        IncidentRepository incidents = mock(IncidentRepository.class);
        IncidentEvidenceRepository evidence = mock(IncidentEvidenceRepository.class);
        Incident incident = new Incident("001", 42L, "OUT_OF_RANGE", IncidentCause.CALOR, start.plusSeconds(4200), start.plusSeconds(5160),
                2, 8, "PAI", "SISTEMA", start);
        ReflectionTestUtils.setField(incident, "id", 1L);
        when(incidents.findOverlapping(eq("001"), any(), any())).thenReturn(List.of(incident));
        IncidentEvidence action = new IncidentEvidence(1L, "E9", EvidenceKind.ACCION, null,
                "Moví el termo a la sombra y cambié los paquetes fríos.", null, "Acción", start.plusSeconds(4800), null, "smoke", start);
        when(evidence.findByIncidentIdInAndKindInOrderByObservedAtAsc(any(), any())).thenReturn(List.of(action));
        when(reports.save(any())).thenAnswer(inv -> {
            Report r = inv.getArgument(0);
            if (r.getId() == null) ReflectionTestUtils.setField(r, "id", 5L);
            return r;
        });
        Map<Integer, ReportVersion> saved = new HashMap<>();
        when(versions.save(any())).thenAnswer(inv -> {
            ReportVersion v = inv.getArgument(0);
            saved.put(v.getVersion(), v);
            return v;
        });
        when(versions.findByReportIdAndVersion(eq(5L), any())).thenAnswer(inv -> Optional.ofNullable(saved.get((Integer) inv.getArgument(1))));

        ReportService service = new ReportService(m, mock(AccessGuard.class), gateway, reports, versions, incidents, evidence, LIMA, 90);
        ReportView view = service.create(new Caller("smoke", true), null, "001", start.toString(), start.plusSeconds(8 * 3600).toString());
        System.out.println("\n[informe] " + view.version().generatedBy() + (view.version().aiMessage() == null ? "" : " · " + view.version().aiMessage()));
        view.sections().forEach(s -> System.out.println("  " + s.key() + " (" + s.generatedBy() + "): " + s.renderedText()));
        assertNotEquals("PLANTILLA", view.version().generatedBy(), view.version().aiMessage());
        assertTrue(view.sections().stream().noneMatch(sec -> sec.renderedText().contains("{{")), "quedaron marcadores sin reemplazar");
    }
}
