package com.dev.vacfy.intelligence.domain.model.aggregates;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/**
 * Protocolo o procedimiento versionado. Cada cambio de texto crea una versión nueva en BORRADOR; un supervisor
 * la aprueba y la versión aprobada anterior del mismo código pasa a REEMPLAZADO. Solo las versiones APROBADO se
 * citan como fuente en los expedientes de incidentes.
 */
@Entity
@Table(name = "protocol_documents",
        uniqueConstraints = @UniqueConstraint(name = "uk_protocol_code_version", columnNames = {"code", "version"}),
        indexes = @Index(name = "idx_protocol_documents_code", columnList = "code"))
@Getter
public class ProtocolDocument {
    public enum Kind { PROTOCOLO, PROCEDIMIENTO }

    public enum Status { BORRADOR, APROBADO, REEMPLAZADO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Código estable del documento, p. ej. PRE-CALOR o NTS-CADENA-FRIO. */
    @Column(nullable = false, length = 40)
    private String code;

    @Column(nullable = false)
    private Integer version;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Kind kind;

    @Column(nullable = false, length = 200)
    private String title;

    /** Referencia de la fuente oficial (norma, resolución, manual), escrita por quien lo sube. */
    @Column(length = 300)
    private String source;

    @Column(nullable = false, columnDefinition = "text")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(name = "created_by", length = 64)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "approved_by", length = 64)
    private String approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    protected ProtocolDocument() { }

    public ProtocolDocument(String code, int version, Kind kind, String title, String source, String content,
                            String createdBy, Instant createdAt) {
        this.code = code;
        this.version = version;
        this.kind = kind;
        this.title = title;
        this.source = source;
        this.content = content;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.status = Status.BORRADOR;
    }

    public void approve(String userId, Instant at) {
        this.status = Status.APROBADO;
        this.approvedBy = userId;
        this.approvedAt = at;
    }

    public void supersede() {
        if (status == Status.APROBADO) status = Status.REEMPLAZADO;
    }

    public boolean isApproved() {
        return status == Status.APROBADO;
    }
}
