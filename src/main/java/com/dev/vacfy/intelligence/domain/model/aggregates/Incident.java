package com.dev.vacfy.intelligence.domain.model.aggregates;

import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.ClosingReason;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.IncidentCause;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.IncidentStatus;
import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/**
 * Investigación de una excursión térmica o falla del sensor, a partir de una alerta. Guarda el rango del termo al
 * abrirse (para no depender de cambios posteriores de lotes) y un resumen de los hechos calculados. El expediente
 * completo son sus evidencias, preguntas y análisis. Después de enviarlo a revisión ya no cambia.
 */
@Entity
@Table(name = "incidents", indexes = {
        @Index(name = "idx_incidents_contenedor", columnList = "contenedor"),
        @Index(name = "idx_incidents_started_at", columnList = "started_at"),
        @Index(name = "idx_incidents_contenedor_created", columnList = "contenedor, created_at"),
        @Index(name = "idx_incidents_created", columnList = "created_at")
}, uniqueConstraints = @UniqueConstraint(name = "uk_incidents_alert", columnNames = "alert_id"))
@Getter
public class Incident {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String contenedor;

    @Column(name = "alert_id")
    private Long alertId;

    @Column(name = "alert_type", length = 32)
    private String alertType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private IncidentCause cause;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncidentStatus status;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    /** Fin de la alerta; null mientras sigue abierta. */
    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "range_min", nullable = false)
    private Double rangeMin;

    @Column(name = "range_max", nullable = false)
    private Double rangeMax;

    @Column(name = "profile_name", length = 120)
    private String profileName;

    @Column(name = "min_temp")
    private Double minTemp;

    @Column(name = "max_temp")
    private Double maxTemp;

    @Column(name = "minutes_out_of_range")
    private Double minutesOutOfRange;

    @Column(name = "gap_count")
    private Integer gapCount;

    @Column(name = "exposed_lots")
    private Integer exposedLots;

    /** Último cálculo de hechos (IncidentFacts en JSON). */
    @Column(name = "facts_json", columnDefinition = "text")
    private String factsJson;

    @Column(name = "questions_asked", nullable = false)
    private Integer questionsAsked;

    /** Contador para los códigos de evidencia E1, E2… */
    @Column(name = "evidence_seq", nullable = false)
    private Integer evidenceSeq;

    @Enumerated(EnumType.STRING)
    @Column(name = "closing_reason", length = 24)
    private ClosingReason closingReason;

    @Column(name = "opened_by", nullable = false, length = 64)
    private String openedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "submitted_by", length = 64)
    private String submittedBy;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "reviewed_by", length = 64)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_notes", length = 1000)
    private String reviewNotes;

    protected Incident() { }

    public Incident(String contenedor, Long alertId, String alertType, IncidentCause cause, Instant startedAt, Instant endedAt,
                    double rangeMin, double rangeMax, String profileName, String openedBy, Instant now) {
        this.contenedor = contenedor;
        this.alertId = alertId;
        this.alertType = alertType;
        this.cause = cause;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
        this.rangeMin = rangeMin;
        this.rangeMax = rangeMax;
        this.profileName = profileName;
        this.openedBy = openedBy;
        this.createdAt = now;
        this.updatedAt = now;
        this.status = IncidentStatus.ABIERTO;
        this.questionsAsked = 0;
        this.evidenceSeq = 0;
    }

    public boolean isLocked() {
        return status.isLocked();
    }

    public String nextEvidenceCode() {
        evidenceSeq = evidenceSeq + 1;
        return "E" + evidenceSeq;
    }

    public void closeWindow(Instant endedAt, Instant now) {
        if (this.endedAt == null && endedAt != null) {
            this.endedAt = endedAt;
            this.updatedAt = now;
        }
    }

    public void updateFacts(Double minTemp, Double maxTemp, double minutesOutOfRange, int gapCount, int exposedLots,
                            String factsJson, Instant now) {
        this.minTemp = minTemp;
        this.maxTemp = maxTemp;
        this.minutesOutOfRange = minutesOutOfRange;
        this.gapCount = gapCount;
        this.exposedLots = exposedLots;
        this.factsJson = factsJson;
        this.updatedAt = now;
    }

    public void startInvestigation(Instant now) {
        if (status == IncidentStatus.ABIERTO) status = IncidentStatus.EN_INVESTIGACION;
        updatedAt = now;
    }

    public void addQuestions(int count, Instant now) {
        questionsAsked = questionsAsked + count;
        updatedAt = now;
    }

    public void endQuestions(ClosingReason reason, Instant now) {
        if (closingReason == null) closingReason = reason;
        updatedAt = now;
    }

    public void submit(String userId, Instant now) {
        status = IncidentStatus.EN_REVISION;
        submittedBy = userId;
        submittedAt = now;
        closingReason = closingReason == null ? ClosingReason.ENVIADO_A_REVISION : closingReason;
        updatedAt = now;
    }

    public void review(String userId, String notes, Instant now) {
        status = IncidentStatus.REVISADO;
        reviewedBy = userId;
        reviewedAt = now;
        reviewNotes = notes;
        updatedAt = now;
    }
}
