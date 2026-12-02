package com.dev.vacfy.intelligence.domain.model.aggregates;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/**
 * Una versión del análisis del expediente: hipótesis no confirmadas (con evidencias), contradicciones, información
 * faltante, cronología preliminar y fuentes de protocolo. generatedBy = IA o PLANTILLA (sin IA: solo cronología y
 * faltantes, sin hipótesis).
 */
@Entity
@Table(name = "incident_analyses", indexes = @Index(name = "idx_incident_analyses_incident", columnList = "incident_id"))
@Getter
public class IncidentAnalysis {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(nullable = false)
    private Integer version;

    @Column(name = "generated_by", nullable = false, length = 12)
    private String generatedBy;

    /** AnalysisRules.Analysis en JSON. */
    @Column(name = "content_json", nullable = false, columnDefinition = "text")
    private String contentJson;

    @Column(length = 80)
    private String model;

    @Column(name = "prompt_version", length = 60)
    private String promptVersion;

    @Column(name = "ai_interaction_id")
    private Long aiInteractionId;

    @Column(name = "ai_message", length = 300)
    private String aiMessage;

    @Column(name = "created_by", nullable = false, length = 64)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IncidentAnalysis() { }

    public IncidentAnalysis(Long incidentId, int version, String generatedBy, String contentJson, String model,
                            String promptVersion, Long aiInteractionId, String aiMessage, String createdBy, Instant createdAt) {
        this.incidentId = incidentId;
        this.version = version;
        this.generatedBy = generatedBy;
        this.contentJson = contentJson;
        this.model = model;
        this.promptVersion = promptVersion;
        this.aiInteractionId = aiInteractionId;
        this.aiMessage = aiMessage == null ? null : aiMessage.substring(0, Math.min(300, aiMessage.length()));
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }
}
