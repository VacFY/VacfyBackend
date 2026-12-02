package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.ReportFacts;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.SectionKey;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reglas de la narrativa del informe:
 * - las cifras van como marcadores {{clave}} que el backend reemplaza; un marcador desconocido invalida la sección;
 * - en el texto de la IA no puede quedar ningún dígito fuera de los marcadores (salvo el código del termo), así no
 *   puede inventar dosis, horas ni totales;
 * - no puede decidir sobre el uso o descarte de vacunas.
 * El personal puede corregir con texto libre (queda su autoría), pero sus marcadores también deben existir.
 */
public final class NarrativeRules {
    public static final int MAX_SECTION = 3000;
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([a-z0-9_.]+)\\s*}}");
    private static final Pattern DIGIT = Pattern.compile("\\d");

    private NarrativeRules() { }

    /** Valida el texto escrito por la IA. Lanza IllegalArgumentException con el motivo. */
    public static void validateGenerated(String text, Set<String> metricKeys, String contenedor) {
        validateCommon(text, metricKeys);
        String withoutPlaceholders = PLACEHOLDER.matcher(text).replaceAll(" ");
        if (contenedor != null && !contenedor.isBlank()) withoutPlaceholders = withoutPlaceholders.replace(contenedor, " ");
        if (DIGIT.matcher(withoutPlaceholders).find()) {
            throw new IllegalArgumentException("hay cifras escritas fuera de los marcadores");
        }
        ClinicalDecisionGuard.require(text, "la sección");
    }

    /** Valida el texto corregido por el personal. */
    public static void validateHuman(String text, Set<String> metricKeys) {
        validateCommon(text, metricKeys);
    }

    private static void validateCommon(String text, Set<String> metricKeys) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("la sección está vacía");
        if (text.length() > MAX_SECTION) throw new IllegalArgumentException("la sección supera " + MAX_SECTION + " caracteres");
        Matcher m = PLACEHOLDER.matcher(text);
        while (m.find()) {
            if (!metricKeys.contains(m.group(1))) throw new IllegalArgumentException("marcador desconocido {{" + m.group(1) + "}}");
        }
    }

    /** Reemplaza los marcadores por los valores calculados. */
    public static String render(String text, Map<String, String> metrics) {
        if (text == null) return null;
        Matcher m = PLACEHOLDER.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(metrics.getOrDefault(m.group(1), "—")));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static List<String> knownRefs(List<String> refs, Collection<String> valid) {
        if (refs == null) return List.of();
        return refs.stream().filter(Objects::nonNull).map(String::strip).filter(valid::contains).distinct().toList();
    }

    public static Optional<SectionKey> sectionKey(String key) {
        if (key == null) return Optional.empty();
        try {
            return Optional.of(SectionKey.valueOf(key.strip().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Texto de respaldo (sin IA) de cada sección, con marcadores. */
    public static String template(SectionKey key, ReportFacts facts) {
        return switch (key) {
            case RESUMEN_OPERATIVO -> "Informe del termo {{termo}} ({{establecimiento}}) entre {{periodo.desde}} y {{periodo.hasta}}. "
                    + "Se registraron {{temp.lecturas}} lecturas de temperatura, {{alertas.total}} alertas y {{incidentes.total}} incidentes. "
                    + "Dosis aplicadas registradas: {{dosis.total}}.";
            case CONDICIONES_TERMICAS -> "Rango del termo: {{temp.rango_min}} – {{temp.rango_max}} °C. Temperatura mínima {{temp.min}} °C, "
                    + "máxima {{temp.max}} °C y promedio {{temp.promedio}} °C. Tiempo en rango: {{temp.pct_en_rango}} %; "
                    + "tiempo fuera de rango: {{temp.minutos_fuera}} min. Vacíos de medición: {{temp.vacios}} "
                    + "(el más largo, {{temp.max_vacio_min}} min).";
            case INCIDENTES -> facts.incidents().isEmpty()
                    ? "No se registraron incidentes en el periodo."
                    : "Se registraron {{incidentes.total}} incidentes: {{incidentes.revisados}} revisados y {{incidentes.pendientes}} "
                    + "pendientes de evaluación. Los expedientes pendientes no tienen conclusiones.";
            case ACCIONES -> facts.actions().isEmpty()
                    ? "No se registraron acciones del personal en el periodo."
                    : "Se registraron {{acciones.total}} acciones u observaciones del personal (ver detalle).";
            case PENDIENTES -> facts.pending().isEmpty()
                    ? "No hay asuntos pendientes."
                    : "Quedan asuntos pendientes: incidentes sin evaluar ({{incidentes.pendientes}}) y alertas abiertas ({{alertas.abiertas}}).";
        };
    }
}
