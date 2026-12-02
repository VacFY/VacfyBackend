package com.dev.vacfy.intelligence.interfaces.rest;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.*;
import com.dev.vacfy.intelligence.domain.model.views.ReportViews.ReportView;
import com.dev.vacfy.intelligence.domain.model.views.ReportViews.SectionView;
import com.dev.vacfy.intelligence.domain.services.IntelligenceTexts;

import java.time.ZoneId;
import java.util.Map;

/**
 * Vista HTML determinística del informe (para imprimir o guardar como PDF desde el navegador). Todo el texto se
 * escapa: nada de lo que escriban la IA o el personal se interpreta como HTML.
 */
final class ReportHtmlRenderer {
    private static final Map<String, String> METRIC_LABELS = Map.ofEntries(
            Map.entry("temp.lecturas", "Lecturas"), Map.entry("temp.min", "Temperatura mínima (°C)"),
            Map.entry("temp.max", "Temperatura máxima (°C)"), Map.entry("temp.promedio", "Temperatura promedio (°C)"),
            Map.entry("temp.pct_en_rango", "Tiempo en rango (%)"), Map.entry("temp.minutos_fuera", "Minutos fuera de rango"),
            Map.entry("temp.vacios", "Vacíos de medición"), Map.entry("temp.max_vacio_min", "Vacío más largo (min)"),
            Map.entry("alertas.total", "Alertas"), Map.entry("alertas.criticas", "Alertas críticas"),
            Map.entry("incidentes.total", "Incidentes"), Map.entry("incidentes.pendientes", "Incidentes pendientes"),
            Map.entry("lotes.presentes", "Lotes en el termo"), Map.entry("dosis.total", "Dosis aplicadas"));

    private ReportHtmlRenderer() { }

    static String render(ReportView v, ZoneId zone) {
        StringBuilder h = new StringBuilder(8192);
        Map<String, String> m = v.metrics();
        h.append("<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .append("<title>Informe VacTy ").append(esc(v.report().contenedor())).append("</title><style>")
                .append("body{font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;max-width:880px;margin:2rem auto;padding:0 1rem;color:#1b1f24;line-height:1.5}")
                .append("h1{font-size:1.5rem;margin-bottom:.25rem}h2{font-size:1.1rem;margin-top:2rem;border-bottom:1px solid #d0d7de;padding-bottom:.25rem}")
                .append("table{border-collapse:collapse;width:100%;font-size:.9rem;margin:.5rem 0}th,td{border:1px solid #d0d7de;padding:.35rem .5rem;text-align:left;vertical-align:top}")
                .append("th{background:#f6f8fa}.meta{color:#57606a;font-size:.9rem}.tag{display:inline-block;font-size:.75rem;padding:0 .4rem;border:1px solid #d0d7de;border-radius:4px;color:#57606a}")
                .append(".note{background:#fff8c5;border:1px solid #d4a72c;padding:.75rem;border-radius:6px;font-size:.9rem}@media print{body{margin:0}}")
                .append("</style></head><body>");

        h.append("<h1>Informe técnico · termo ").append(esc(v.report().contenedor())).append("</h1>")
                .append("<p class=\"meta\">").append(v.report().scopeType().equals("JORNADA") ? "Jornada " + v.report().jornadaId() : "Periodo")
                .append(" · ").append(esc(m.getOrDefault("periodo.desde", ""))).append(" – ").append(esc(m.getOrDefault("periodo.hasta", "")))
                .append(" · Establecimiento: ").append(esc(m.getOrDefault("establecimiento", "—"))).append("<br>")
                .append("Estado: <strong>").append(esc(v.report().status())).append("</strong> · Versión ").append(v.version().version())
                .append(" (").append(esc(v.version().generatedBy())).append(", ").append(esc(IntelligenceTexts.dateTime(v.version().createdAt(), zone))).append(")");
        if (v.report().approvedAt() != null) {
            h.append(" · Aprobada la versión ").append(v.report().approvedVersion()).append(" el ")
                    .append(esc(IntelligenceTexts.dateTime(v.report().approvedAt(), zone)));
        }
        h.append("</p>");

        for (SectionView s : v.sections()) {
            h.append("<h2>").append(esc(s.title())).append(" <span class=\"tag\">").append(esc(s.generatedBy())).append("</span></h2>")
                    .append("<p>").append(esc(s.renderedText())).append("</p>");
            if (!s.refs().isEmpty()) h.append("<p class=\"meta\">Registros: ").append(esc(String.join(", ", s.refs()))).append("</p>");
        }

        h.append("<h2>Indicadores (calculados por el sistema)</h2><table><tbody>");
        METRIC_LABELS.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(e ->
                h.append("<tr><th>").append(esc(e.getValue())).append("</th><td>").append(esc(m.getOrDefault(e.getKey(), "—"))).append("</td></tr>"));
        h.append("</tbody></table>");
        if (v.readingsTruncated()) h.append("<p class=\"note\">El periodo tiene más lecturas de las que se procesan en un informe; se usaron las primeras.</p>");

        h.append("<h2>Alertas</h2>");
        if (v.alerts().isEmpty()) h.append("<p>Sin alertas.</p>");
        else {
            h.append("<table><thead><tr><th>Ref.</th><th>Tipo</th><th>Severidad</th><th>Estado</th><th>Inicio</th><th>Fin</th><th>Detalle</th></tr></thead><tbody>");
            for (AlertRow a : v.alerts()) {
                h.append("<tr><td>").append(esc(a.ref())).append("</td><td>").append(esc(a.type())).append("</td><td>").append(esc(a.severity()))
                        .append("</td><td>").append(esc(a.status())).append("</td><td>").append(esc(IntelligenceTexts.dateTime(a.startedAt(), zone)))
                        .append("</td><td>").append(esc(IntelligenceTexts.dateTime(a.resolvedAt(), zone))).append("</td><td>").append(esc(a.title())).append("</td></tr>");
            }
            h.append("</tbody></table>");
        }

        h.append("<h2>Incidentes</h2>");
        if (v.incidents().isEmpty()) h.append("<p>Sin incidentes.</p>");
        else {
            h.append("<table><thead><tr><th>Ref.</th><th>Causa calculada</th><th>Revisión</th><th>Inicio</th><th>Fin</th><th>Lotes expuestos</th></tr></thead><tbody>");
            for (IncidentRow i : v.incidents()) {
                h.append("<tr><td>").append(esc(i.ref())).append("</td><td>").append(esc(i.cause())).append("</td><td>")
                        .append(i.reviewed() ? "Revisado" : "Pendiente de evaluación").append("</td><td>")
                        .append(esc(IntelligenceTexts.dateTime(i.startedAt(), zone))).append("</td><td>")
                        .append(esc(IntelligenceTexts.dateTime(i.endedAt(), zone))).append("</td><td>")
                        .append(i.exposedLots() == null ? "—" : i.exposedLots()).append("</td></tr>");
            }
            h.append("</tbody></table>");
        }

        h.append("<h2>Lotes</h2>");
        if (v.lots().isEmpty()) h.append("<p>Sin lotes en el periodo.</p>");
        else {
            h.append("<table><thead><tr><th>Ref.</th><th>Vacuna</th><th>Lote</th><th>Vence</th><th>Estado</th><th>Ingreso</th><th>Retiro</th></tr></thead><tbody>");
            for (LotRow l : v.lots()) {
                h.append("<tr><td>").append(esc(l.ref())).append("</td><td>").append(esc(l.vaccine())).append("</td><td>").append(esc(l.lotNumber()))
                        .append("</td><td>").append(esc(l.expiryDate())).append("</td><td>").append(esc(l.status())).append("</td><td>")
                        .append(esc(IntelligenceTexts.dateTime(l.registeredAt(), zone))).append("</td><td>")
                        .append(esc(l.closedAt() == null ? "—" : IntelligenceTexts.dateTime(l.closedAt(), zone)
                                + (l.closeReason() == null ? "" : " · " + l.closeReason()))).append("</td></tr>");
            }
            h.append("</tbody></table>");
        }

        if (!v.doses().isEmpty()) {
            h.append("<h2>Dosis aplicadas</h2><table><thead><tr><th>Vacuna</th><th>Dosis</th></tr></thead><tbody>");
            for (DoseRow d : v.doses()) {
                h.append("<tr><td>").append(esc(d.vaccine())).append("</td><td>").append(d.doses()).append("</td></tr>");
            }
            h.append("</tbody></table>");
        }

        h.append("<h2>Acciones registradas</h2>");
        if (v.actions().isEmpty()) h.append("<p>Sin acciones registradas.</p>");
        else {
            h.append("<table><thead><tr><th>Momento</th><th>Acción</th><th>Fuente</th></tr></thead><tbody>");
            for (ActionRow a : v.actions()) {
                h.append("<tr><td>").append(esc(IntelligenceTexts.dateTime(a.at(), zone))).append("</td><td>").append(esc(a.description()))
                        .append("</td><td>").append(esc(a.source())).append("</td></tr>");
            }
            h.append("</tbody></table>");
        }

        h.append("<h2>Pendientes</h2>");
        if (v.pending().isEmpty()) h.append("<p>Sin pendientes.</p>");
        else {
            h.append("<ul>");
            v.pending().forEach(p -> h.append("<li>").append(esc(p)).append("</li>"));
            h.append("</ul>");
        }

        h.append("<p class=\"note\">").append(esc(v.disclaimer())).append("</p></body></html>");
        return h.toString();
    }

    static String esc(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder(text.length() + 16);
        for (char c : text.toCharArray()) {
            switch (c) {
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '&' -> sb.append("&amp;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
