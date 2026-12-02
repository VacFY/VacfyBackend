package com.dev.vacfy.intelligence.domain.model.views;

import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentFacts;
import com.dev.vacfy.intelligence.domain.services.AnalysisRules;

import java.time.Instant;
import java.util.List;

/** Respuestas de Incident Intelligence. */
public final class IncidentViews {
    private IncidentViews() { }

    public record IncidentSummaryView(Long id, String contenedor, Long alertId, String alertType, String cause, String status,
                                      Instant startedAt, Instant endedAt, Double minTemp, Double maxTemp,
                                      Double minutesOutOfRange, Integer exposedLots, Integer questionsAsked,
                                      Instant createdAt, Instant reviewedAt) { }

    public record EvidenceView(String code, String kind, String factKey, String statement, String value, String source,
                               Instant observedAt, String createdBy, Instant createdAt) { }

    public record QuestionView(Long id, String factKey, String text, String answerType, List<String> options, String reason,
                               String origin, String status, String evidenceCode, Instant createdAt, Instant answeredAt) { }

    /** Hipótesis: siempre NO_CONFIRMADA. */
    public record HypothesisView(String statement, List<String> supportingEvidence, List<String> contradictingEvidence,
                                 String confidence, String status) { }

    public record AnalysisView(int version, String generatedBy, List<HypothesisView> hypotheses,
                               List<AnalysisRules.Contradiction> contradictions, List<String> unknowns,
                               List<AnalysisRules.TimelineItem> timeline, List<AnalysisRules.SourceRef> sources,
                               String model, String promptVersion, String aiMessage, Instant createdAt) { }

    public record ReviewView(String submittedBy, Instant submittedAt, String reviewedBy, Instant reviewedAt, String notes,
                             String closingReason) { }

    /** Expediente completo. */
    public record IncidentDossierView(IncidentSummaryView incident, double rangeMin, double rangeMax, String profileName,
                                      IncidentFacts facts, List<EvidenceView> evidence, List<QuestionView> questions,
                                      AnalysisView analysis, ReviewView review, int maxQuestions, String disclaimer) { }

    /**
     * Turno de preguntas.
     *
     * @param finished    true = ya no hay más preguntas (finishedReason dice por qué)
     * @param generatedBy IA, BANCO (sin IA) o EXISTENTES (había preguntas pendientes)
     */
    public record QuestionTurnView(Long incidentId, List<QuestionView> questions, boolean finished, String finishedReason,
                                   String generatedBy, String aiMessage, int asked, int maxQuestions) { }
}
