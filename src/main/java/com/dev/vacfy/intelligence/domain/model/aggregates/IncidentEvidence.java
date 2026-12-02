package com.dev.vacfy.intelligence.domain.model.aggregates;

import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.EvidenceKind;
import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/**
 * Evidencia del expediente, con un código estable (E1, E2…) que citan las hipótesis y la cronología. Las calculadas
 * por el sistema (SENSOR, ALERTA, LOTE) se actualizan en su lugar mientras el incidente está abierto; las del
 * personal (RESPUESTA, ACCION, NOTA) no se modifican.
 */
@Entity
@Table(name = "incident_evidence", indexes = @Index(name = "idx_incident_evidence_incident", columnList = "incident_id"),
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_incident_evidence_code", columnNames = {"incident_id", "code"}),
                @UniqueConstraint(name = "uk_incident_evidence_client", columnNames = {"incident_id", "client_id"})
        })
@Getter
public class IncidentEvidence {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "incident_id", nullable = false)
    private Long incidentId;

    @Column(nullable = false, length = 8)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private EvidenceKind kind;

    /** Dato al que se refiere: sensor.resumen, lote.5, alerta.12 o un FactKey (termo_abierto…). */
    @Column(name = "fact_key", length = 40)
    private String factKey;

    @Column(nullable = false, length = 1200)
    private String statement;

    @Column(name = "fact_value", length = 500)
    private String value;

    @Column(length = 200)
    private String source;

    @Column(name = "observed_at")
    private Instant observedAt;

    /** Id generado en el celular para reenviar sin duplicar (modo sin conexión). */
    @Column(name = "client_id", length = 64)
    private String clientId;

    @Column(name = "created_by", nullable = false, length = 64)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected IncidentEvidence() { }

    public IncidentEvidence(Long incidentId, String code, EvidenceKind kind, String factKey, String statement, String value,
                            String source, Instant observedAt, String clientId, String createdBy, Instant createdAt) {
        this.incidentId = incidentId;
        this.code = code;
        this.kind = kind;
        this.factKey = factKey;
        this.statement = truncate(statement, 1200);
        this.value = truncate(value, 500);
        this.source = truncate(source, 200);
        this.observedAt = observedAt;
        this.clientId = clientId;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    /** Solo para evidencias calculadas por el sistema. */
    public void refresh(String statement, String value, Instant observedAt, Instant now) {
        this.statement = truncate(statement, 1200);
        this.value = truncate(value, 500);
        this.observedAt = observedAt;
        this.updatedAt = now;
    }

    private static String truncate(String text, int max) {
        if (text == null) return null;
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
