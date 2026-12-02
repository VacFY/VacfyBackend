package com.dev.vacfy.intelligence.domain.model.aggregates;

import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.AnswerType;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.QuestionOrigin;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.QuestionStatus;
import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/** Pregunta al personal sobre un dato de la lista cerrada (FactKey). Su respuesta se guarda como evidencia. */
@Entity
@Table(name = "incident_questions", indexes = @Index(name = "idx_incident_questions_incident", columnList = "incident_id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_incident_questions_fact", columnNames = {"incident_id", "fact_key"}))
@Getter
public class IncidentQuestion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(name = "fact_key", nullable = false, length = 40)
    private String factKey;

    @Column(nullable = false, length = 300)
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(name = "answer_type", nullable = false, length = 8)
    private AnswerType answerType;

    /** Opciones separadas por "|" (solo OPCION). */
    @Column(length = 400)
    private String options;

    @Column(length = 300)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private QuestionOrigin origin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private QuestionStatus status;

    @Column(name = "evidence_code", length = 8)
    private String evidenceCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "answered_by", length = 64)
    private String answeredBy;

    @Column(name = "answered_at")
    private Instant answeredAt;

    protected IncidentQuestion() { }

    public IncidentQuestion(Long incidentId, String factKey, String text, AnswerType answerType, String options, String reason,
                            QuestionOrigin origin, Instant createdAt) {
        this.incidentId = incidentId;
        this.factKey = factKey;
        this.text = text;
        this.answerType = answerType;
        this.options = options;
        this.reason = reason;
        this.origin = origin;
        this.status = QuestionStatus.PENDIENTE;
        this.createdAt = createdAt;
    }

    public void answer(String evidenceCode, String userId, Instant at) {
        this.status = QuestionStatus.RESPONDIDA;
        this.evidenceCode = evidenceCode;
        this.answeredBy = userId;
        this.answeredAt = at;
    }

    public java.util.List<String> optionList() {
        return options == null || options.isBlank() ? java.util.List.of() : java.util.List.of(options.split("\\|"));
    }
}
