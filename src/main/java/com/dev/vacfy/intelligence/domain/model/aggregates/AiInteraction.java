package com.dev.vacfy.intelligence.domain.model.aggregates;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/**
 * Auditoría de cada llamada a la IA: tarea, versión de prompt, modelo, hechos enviados, salida validada, tokens,
 * latencia y resultado. Nunca guarda la API key ni datos de pacientes.
 */
@Entity
@Table(name = "ai_interactions", indexes = {
        @Index(name = "idx_ai_interactions_created_at", columnList = "created_at"),
        @Index(name = "idx_ai_interactions_subject", columnList = "subject_type, subject_id")
})
@Getter
public class AiInteraction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String task;

    @Column(name = "prompt_version", nullable = false, length = 60)
    private String promptVersion;

    @Column(length = 80)
    private String model;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "subject_type", length = 20)
    private String subjectType;

    @Column(name = "subject_id", length = 64)
    private String subjectId;

    @Column(name = "user_id", length = 64)
    private String userId;

    /** SHA-256 de los hechos enviados (para comparar llamadas sin leer el JSON). */
    @Column(name = "input_hash", length = 64)
    private String inputHash;

    @Column(name = "input_json", columnDefinition = "text")
    private String inputJson;

    @Column(name = "output_json", columnDefinition = "text")
    private String outputJson;

    @Column(name = "input_tokens")
    private Long inputTokens;

    @Column(name = "output_tokens")
    private Long outputTokens;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @Column(name = "error", length = 300)
    private String error;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AiInteraction() { }

    public AiInteraction(String task, String promptVersion, String subjectType, String subjectId, String userId,
                         String inputHash, String inputJson, Instant createdAt) {
        this.task = task;
        this.promptVersion = promptVersion;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.userId = userId;
        this.inputHash = inputHash;
        this.inputJson = inputJson;
        this.createdAt = createdAt;
        this.status = "PENDING";
    }

    public void complete(String status, String model, String outputJson, Long inputTokens, Long outputTokens,
                         long latencyMs, String error) {
        this.status = status;
        this.model = model;
        this.outputJson = outputJson;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.latencyMs = latencyMs;
        this.error = error == null ? null : (error.length() > 300 ? error.substring(0, 300) : error);
    }

    public void reject(String reason) {
        this.status = "REJECTED";
        this.error = reason == null ? null : (reason.length() > 300 ? reason.substring(0, 300) : reason);
    }
}
