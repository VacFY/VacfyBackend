package com.dev.vacfy.intelligence.domain.model.aggregates;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.ReportStatus;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.ScopeType;
import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/**
 * Informe técnico de una jornada o de un periodo de un termo. Cada cambio crea una versión (ReportVersion) con su
 * autoría; un supervisor aprueba una versión concreta. Si se corrige después de aprobado, vuelve a BORRADOR.
 */
@Entity
@Table(name = "reports", indexes = {
        @Index(name = "idx_reports_contenedor", columnList = "contenedor"),
        @Index(name = "idx_reports_contenedor_created", columnList = "contenedor, created_at"),
        @Index(name = "idx_reports_created", columnList = "created_at")
})
@Getter
public class Report {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String contenedor;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", nullable = false, length = 12)
    private ScopeType scopeType;

    @Column(name = "jornada_id")
    private Long jornadaId;

    @Column(name = "period_from", nullable = false)
    private Instant periodFrom;

    @Column(name = "period_to", nullable = false)
    private Instant periodTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ReportStatus status;

    @Column(name = "current_version", nullable = false)
    private Integer currentVersion;

    @Column(name = "approved_version")
    private Integer approvedVersion;

    @Column(name = "created_by", nullable = false, length = 64)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "approved_by", length = 64)
    private String approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    protected Report() { }

    public Report(String contenedor, ScopeType scopeType, Long jornadaId, Instant periodFrom, Instant periodTo,
                  String createdBy, Instant now) {
        this.contenedor = contenedor;
        this.scopeType = scopeType;
        this.jornadaId = jornadaId;
        this.periodFrom = periodFrom;
        this.periodTo = periodTo;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedAt = now;
        this.status = ReportStatus.BORRADOR;
        this.currentVersion = 0;
    }

    public int nextVersion(Instant now) {
        currentVersion = currentVersion + 1;
        status = ReportStatus.BORRADOR;
        updatedAt = now;
        return currentVersion;
    }

    public void approve(String userId, Instant now) {
        status = ReportStatus.APROBADO;
        approvedBy = userId;
        approvedAt = now;
        approvedVersion = currentVersion;
        updatedAt = now;
    }
}
