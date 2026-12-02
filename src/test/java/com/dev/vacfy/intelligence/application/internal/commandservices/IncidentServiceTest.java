package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiGateway;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiResult;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs.IncidentAnalysisOutput;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs.IncidentQuestionsOutput;
import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;
import com.dev.vacfy.intelligence.domain.model.aggregates.Incident;
import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentAnalysis;
import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentEvidence;
import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentQuestion;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.intelligence.domain.model.valueobjects.FactKey;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.*;
import com.dev.vacfy.intelligence.domain.model.views.IncidentViews.QuestionTurnView;
import com.dev.vacfy.intelligence.domain.model.views.IncidentViews.QuestionView;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.*;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.AlertData;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.ContainerRangeData;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IncidentServiceTest {
    private static final Instant START = Instant.parse("2026-12-02T14:00:00Z");
    private final MonitoringContextFacade monitoring = mock(MonitoringContextFacade.class);
    private final AccessGuard accessGuard = mock(AccessGuard.class);
    private final AiGateway ai = mock(AiGateway.class);
    private final IncidentRepository incidents = mock(IncidentRepository.class);
    private final IncidentEvidenceRepository evidence = mock(IncidentEvidenceRepository.class);
    private final IncidentQuestionRepository questions = mock(IncidentQuestionRepository.class);
    private final IncidentAnalysisRepository analyses = mock(IncidentAnalysisRepository.class);
    private final Caller nurse = new Caller("u1", false);
    private IncidentService service;
    private Incident incident;
    private final List<IncidentQuestion> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new IncidentService(monitoring, accessGuard, ai, mock(ProtocolService.class), incidents, evidence, questions,
                analyses, ZoneId.of("America/Lima"), 8, 30, 15, 90);
        incident = new Incident("001", 10L, "OUT_OF_RANGE", IncidentCause.CALOR, START, null, 2, 8, "PAI", "SISTEMA", START);
        ReflectionTestUtils.setField(incident, "id", 1L);
        when(incidents.findById(1L)).thenReturn(Optional.of(incident));
        when(incidents.save(any())).thenAnswer(inv -> inv.getArgument(0));
        IncidentQuestion answered = new IncidentQuestion(1L, FactKey.TERMO_ABIERTO.key(), FactKey.TERMO_ABIERTO.question(),
                AnswerType.SI_NO, null, null, QuestionOrigin.BANCO, START);
        answered.answer("E5", "u1", START);
        stored.add(answered);
        when(questions.findByIncidentIdOrderByIdAsc(1L)).thenAnswer(inv -> List.copyOf(stored));
        when(questions.save(any())).thenAnswer(inv -> {
            IncidentQuestion q = inv.getArgument(0);
            stored.add(q);
            return q;
        });
        when(evidence.findByIncidentIdOrderByIdAsc(1L)).thenReturn(List.of());
    }

    @Test
    void withoutAiQuestionsComeFromTheBankAndNeverRepeat() {
        when(ai.generate(any(), eq(IncidentQuestionsOutput.class)))
                .thenReturn(AiResult.failed(AiResult.Status.UNAVAILABLE, "incident-questions@v1", 3L, "Sin conexión con la IA."));
        QuestionTurnView turn = service.nextQuestions(nurse, 1L);
        assertEquals("BANCO", turn.generatedBy());
        assertEquals("Sin conexión con la IA.", turn.aiMessage());
        assertEquals(3, turn.questions().size());
        assertTrue(turn.questions().stream().noneMatch(q -> q.factKey().equals("termo_abierto")));
        assertTrue(turn.questions().stream().map(QuestionView::factKey)
                .allMatch(k -> FactKey.fromKey(k).orElseThrow().appliesTo(IncidentCause.CALOR)));
        assertEquals(IncidentStatus.EN_INVESTIGACION, incident.getStatus());

        // Hay pendientes: se devuelven las mismas, sin pedir más a la IA
        QuestionTurnView again = service.nextQuestions(nurse, 1L);
        assertEquals("EXISTENTES", again.generatedBy());
        verify(ai, times(1)).generate(any(), any());
    }

    @Test
    void aiQuestionsAreFilteredAgainstWhatIsAlreadyKnown() {
        when(ai.generate(any(), eq(IncidentQuestionsOutput.class))).thenReturn(new AiResult<>(AiResult.Status.OK,
                new IncidentQuestionsOutput(List.of(
                        new IncidentQuestionsOutput.Pregunta("termo_abierto", "¿Se abrió el termo?", "SI_NO", List.of(), "repetida"),
                        new IncidentQuestionsOutput.Pregunta("exposicion_solar", "¿El termo estuvo al sol a las 14:00?", "SI_NO", List.of(), "calor")),
                        false), "claude-opus-5-5", "incident-questions@v1", 4L, null));
        QuestionTurnView turn = service.nextQuestions(nurse, 1L);
        assertEquals("IA", turn.generatedBy());
        assertEquals(List.of("exposicion_solar"), turn.questions().stream().map(QuestionView::factKey).toList());
    }

    @Test
    void aiCanDeclareThatNothingElseIsNeeded() {
        when(ai.generate(any(), eq(IncidentQuestionsOutput.class))).thenReturn(new AiResult<>(AiResult.Status.OK,
                new IncidentQuestionsOutput(List.of(), true), "claude-opus-5-5", "incident-questions@v1", 4L, null));
        QuestionTurnView turn = service.nextQuestions(nurse, 1L);
        assertTrue(turn.finished());
        assertEquals("SIN_MAS_PREGUNTAS", turn.finishedReason());
    }

    @Test
    void resendingAnAnswerFromThePhoneDoesNotDuplicateIt() {
        when(evidence.existsByIncidentIdAndClientId(1L, "c-1")).thenReturn(true);
        when(analyses.findFirstByIncidentIdOrderByVersionDesc(1L)).thenReturn(Optional.empty());
        service.answer(nurse, 1L, List.of(new IncidentService.AnswerCommand(99L, "Sí", "c-1", null)));
        verify(evidence, never()).save(any());
    }

    @Test
    void aDossierUnderReviewCannotChange() {
        incident.submit("u1", START);
        assertThrows(IntelligenceException.class, () -> service.nextQuestions(nurse, 1L));
        assertThrows(IntelligenceException.class, () -> service.addEvidence(nurse, 1L, "NOTA", "Una nota más", null, null));
    }

    @Test
    void onlySupervisorsReview() {
        incident.submit("u1", START);
        IntelligenceException e = assertThrows(IntelligenceException.class, () -> service.review(nurse, 1L, "ok"));
        assertEquals(IntelligenceException.Kind.FORBIDDEN, e.getKind());
    }

    @Test
    void withoutAiTheAnalysisKeepsTimelineAndKnownActions() {
        IncidentEvidence action = new IncidentEvidence(1L, "E7", EvidenceKind.ACCION, null, "Cambié los paquetes fríos.", null,
                "Acción", START.plusSeconds(300), "c-9", "u1", START);
        when(evidence.findByIncidentIdOrderByIdAsc(1L)).thenReturn(List.of(action));
        when(ai.generate(any(), eq(IncidentAnalysisOutput.class)))
                .thenReturn(AiResult.failed(AiResult.Status.BUDGET_EXHAUSTED, "incident-analysis@v1", null, "Presupuesto agotado."));
        service.analyze(nurse, 1L);
        ArgumentCaptor<IncidentAnalysis> saved = ArgumentCaptor.forClass(IncidentAnalysis.class);
        verify(analyses).save(saved.capture());
        assertEquals("PLANTILLA", saved.getValue().getGeneratedBy());
        assertTrue(saved.getValue().getContentJson().contains("Cambié los paquetes fríos."));
        assertFalse(saved.getValue().getContentJson().contains(FactKey.ACCIONES_TOMADAS.question()));
        assertTrue(saved.getValue().getContentJson().contains(FactKey.EXPOSICION_SOLAR.question()));
    }

    @Test
    void causeComesFromTheAlertAndTheRange() {
        ContainerRangeData range = new ContainerRangeData("PAI", 2, 8, true, false);
        assertEquals(IncidentCause.CALOR, IncidentService.causeOf(alert("OUT_OF_RANGE", 9.5), range));
        assertEquals(IncidentCause.FRIO, IncidentService.causeOf(alert("OUT_OF_RANGE", 1.0), range));
        assertEquals(IncidentCause.SIN_DATOS, IncidentService.causeOf(alert("SENSOR_OFFLINE", null), range));
        assertEquals(IncidentCause.OTRO, IncidentService.causeOf(alert("RAPID_CHANGE", 5.0), range));
    }

    private static AlertData alert(String type, Double trigger) {
        return new AlertData(10L, "001", type, "WARNING", "ACTIVE", "t", "m", trigger, trigger, trigger, START, null, null);
    }
}
