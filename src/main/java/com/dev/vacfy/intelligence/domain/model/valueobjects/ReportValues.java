package com.dev.vacfy.intelligence.domain.model.valueobjects;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Tipos de Reporting Intelligence. */
public final class ReportValues {
    private ReportValues() { }

    public enum ReportStatus { BORRADOR, APROBADO }

    public enum ScopeType { JORNADA, PERIODO }

    public enum SectionKey {
        RESUMEN_OPERATIVO("Resumen operativo"),
        CONDICIONES_TERMICAS("Condiciones térmicas"),
        INCIDENTES("Incidentes"),
        ACCIONES("Acciones realizadas"),
        PENDIENTES("Asuntos pendientes");

        private final String title;

        SectionKey(String title) {
            this.title = title;
        }

        public String title() {
            return title;
        }
    }

    public record AlertRow(String ref, Long id, String type, String severity, String status, String title,
                           Instant startedAt, Instant resolvedAt) { }

    /** status: estado de revisión del expediente (las hipótesis no se incluyen en el informe). */
    public record IncidentRow(String ref, Long id, String cause, String status, Instant startedAt, Instant endedAt,
                              Integer exposedLots, boolean reviewed) { }

    public record LotRow(String ref, Long id, String vaccine, String lotNumber, String expiryDate, String status,
                         Instant registeredAt, Instant closedAt, String closeReason) { }

    public record DoseRow(Long vaccineId, String vaccine, int doses) { }

    /** Acción registrada por el personal en un expediente (o la observación de cierre de la jornada). */
    public record ActionRow(String ref, String description, Instant at, String source) { }

    /**
     * Hechos del informe, calculados por código. metrics: clave → valor ya formateado (lo que reemplaza a {{clave}}).
     * refs: referencias válidas a registros (alerta:12, incidente:3, lote:5, jornada:2).
     */
    public record ReportFacts(Map<String, String> metrics, List<AlertRow> alerts, List<IncidentRow> incidents,
                              List<LotRow> lots, List<DoseRow> doses, List<ActionRow> actions, List<String> pending,
                              List<String> refs, boolean readingsTruncated) { }

    /**
     * Sección del informe. text puede contener marcadores {{clave}}; renderedText ya los tiene reemplazados.
     *
     * @param generatedBy IA, PLANTILLA o USUARIO
     */
    public record Section(String key, String title, String text, List<String> refs, String generatedBy) { }
}
