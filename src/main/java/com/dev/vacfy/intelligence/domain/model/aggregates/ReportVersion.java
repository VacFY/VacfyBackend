package com.dev.vacfy.intelligence.domain.model.aggregates;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/**
 * Versión de un informe: hechos calculados (cifras y tablas con referencias a los registros originales), secciones
 * con marcadores y quién la escribió (IA, PLANTILLA, MIXTO o USUARIO, más el usuario que la pidió o corrigió).
 */
@Entity
@Table(name = "report_versions", indexes = @Index(name = "idx_report_versions_report", columnList = "report_id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_report_versions", columnNames = {"report_id", "version"}))
@Getter
public class ReportVersion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "report_id", nullable = false)
    private Long reportId;

    @Column(nullable = false)
    private Integer version;

    @Column(name = "generated_by", nullable = false, length = 12)
    private String generatedBy;

    @Column(name = "facts_json", nullable = false, columnDefinition = "text")
    private String factsJson;

    @Column(name = "sections_json", nullable = false, columnDefinition = "text")
    private String sectionsJson;

    @Column(length = 80)
    private String model;

    @Column(name = "prompt_version", length = 60)
    private String promptVersion;

    @Column(name = "ai_interaction_id")
    private Long aiInteractionId;

    @Column(name = "ai_message", length = 300)
    private String aiMessage;

    @Column(name = "author_id", nullable = false, length = 64)
    private String authorId;

    @Column(length = 500)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ReportVersion() { }

    public ReportVersion(Long reportId, int version, String generatedBy, String factsJson, String sectionsJson, String model,
                         String promptVersion, Long aiInteractionId, String aiMessage, String authorId, String note, Instant createdAt) {
        this.reportId = reportId;
        this.version = version;
        this.generatedBy = generatedBy;
        this.factsJson = factsJson;
        this.sectionsJson = sectionsJson;
        this.model = model;
        this.promptVersion = promptVersion;
        this.aiInteractionId = aiInteractionId;
        this.aiMessage = aiMessage == null ? null : aiMessage.substring(0, Math.min(300, aiMessage.length()));
        this.authorId = authorId;
        this.note = note;
        this.createdAt = createdAt;
    }
}
