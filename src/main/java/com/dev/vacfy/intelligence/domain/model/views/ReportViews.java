package com.dev.vacfy.intelligence.domain.model.views;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Respuestas de Reporting Intelligence. */
public final class ReportViews {
    private ReportViews() { }

    public record ReportSummaryView(Long id, String contenedor, String scopeType, Long jornadaId, Instant periodFrom,
                                    Instant periodTo, String status, int currentVersion, Integer approvedVersion,
                                    String createdBy, Instant createdAt, String approvedBy, Instant approvedAt) { }

    /** Sección lista para mostrar: text con marcadores y renderedText con las cifras del sistema. */
    public record SectionView(String key, String title, String text, String renderedText, List<String> refs, String generatedBy) { }

    public record VersionSummaryView(int version, String generatedBy, String authorId, String note, String model,
                                     String promptVersion, String aiMessage, Instant createdAt) { }

    public record ReportView(ReportSummaryView report, VersionSummaryView version, List<SectionView> sections,
                             Map<String, String> metrics, List<AlertRow> alerts, List<IncidentRow> incidents,
                             List<LotRow> lots, List<DoseRow> doses, List<ActionRow> actions, List<String> pending,
                             boolean readingsTruncated, String disclaimer) { }
}
