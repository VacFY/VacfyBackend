package com.dev.vacfy.intelligence.domain.services;

import java.time.Instant;
import java.util.*;

/**
 * Valida el análisis que propone la IA contra el expediente real: toda hipótesis y todo hecho de la cronología
 * deben citar evidencias que existan; las referencias inventadas se eliminan; las hipótesis nunca quedan como
 * confirmadas; la cronología toma la hora de la primera evidencia citada (no la que escriba el modelo).
 */
public final class AnalysisRules {
    public static final int MAX_HYPOTHESES = 5;
    public static final int MAX_TIMELINE = 20;
    public static final int MAX_UNKNOWNS = 12;

    public record Hypothesis(String statement, List<String> supporting, List<String> contradicting, String confidence) { }

    public record Contradiction(String description, List<String> evidence) { }

    public record TimelineItem(Instant at, String fact, List<String> evidence) { }

    public record SourceRef(String fragmentId, String citation) { }

    public record Analysis(List<Hypothesis> hypotheses, List<Contradiction> contradictions, List<String> unknowns,
                           List<TimelineItem> timeline, List<SourceRef> sources) { }

    /** Lo que propone la IA, sin validar. */
    public record Suggested(List<Hypothesis> hypotheses, List<Contradiction> contradictions, List<String> unknowns,
                            List<TimelineItem> timeline, List<String> sources) { }

    private AnalysisRules() { }

    /**
     * @param evidenceTimes código de evidencia (E1…) → momento observado
     * @param fragments     id de fragmento (F12…) → cita "CODIGO vN · Sección"
     */
    public static Analysis sanitize(Suggested s, Map<String, Instant> evidenceTimes, Map<String, String> fragments) {
        List<Hypothesis> hypotheses = new ArrayList<>();
        for (Hypothesis h : nonNull(s.hypotheses())) {
            if (hypotheses.size() >= MAX_HYPOTHESES) break;
            String statement = clean(h.statement(), 400);
            if (statement == null || ClinicalDecisionGuard.violates(statement)) continue;
            List<String> supporting = known(h.supporting(), evidenceTimes.keySet());
            if (supporting.isEmpty()) continue; // sin evidencias existentes no hay hipótesis
            List<String> contradicting = known(h.contradicting(), evidenceTimes.keySet());
            String confidence = "MEDIA".equals(h.confidence()) ? "MEDIA" : "BAJA";
            hypotheses.add(new Hypothesis(statement, supporting, contradicting, confidence));
        }

        List<Contradiction> contradictions = new ArrayList<>();
        for (Contradiction c : nonNull(s.contradictions())) {
            String description = clean(c.description(), 400);
            List<String> evidence = known(c.evidence(), evidenceTimes.keySet());
            if (description == null || evidence.isEmpty()) continue;
            contradictions.add(new Contradiction(description, evidence));
        }

        List<String> unknowns = new ArrayList<>();
        for (String u : nonNull(s.unknowns())) {
            String text = clean(u, 200);
            if (text != null && !unknowns.contains(text) && unknowns.size() < MAX_UNKNOWNS) unknowns.add(text);
        }

        List<TimelineItem> timeline = new ArrayList<>();
        for (TimelineItem t : nonNull(s.timeline())) {
            if (timeline.size() >= MAX_TIMELINE) break;
            String fact = clean(t.fact(), 300);
            List<String> evidence = known(t.evidence(), evidenceTimes.keySet());
            if (fact == null || evidence.isEmpty() || ClinicalDecisionGuard.violates(fact)) continue;
            // La primera evidencia citada marca el momento del hecho (así lo pide el prompt)
            Instant at = evidence.stream().map(evidenceTimes::get).filter(Objects::nonNull).findFirst().orElse(null);
            timeline.add(new TimelineItem(at, fact, evidence));
        }
        timeline.sort(Comparator.comparing(TimelineItem::at, Comparator.nullsLast(Comparator.naturalOrder())));

        List<SourceRef> sources = new ArrayList<>();
        for (String id : nonNull(s.sources())) {
            String key = id == null ? null : id.strip();
            if (key != null && fragments.containsKey(key) && sources.stream().noneMatch(r -> r.fragmentId().equals(key))) {
                sources.add(new SourceRef(key, fragments.get(key)));
            }
        }
        return new Analysis(hypotheses, contradictions, unknowns, timeline, sources);
    }

    private static List<String> known(List<String> codes, Set<String> existing) {
        if (codes == null) return List.of();
        return codes.stream().filter(Objects::nonNull).map(String::strip).filter(existing::contains).distinct().toList();
    }

    private static String clean(String text, int max) {
        if (text == null || text.isBlank()) return null;
        String t = text.strip();
        return t.length() > max ? t.substring(0, max - 1) + "…" : t;
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list;
    }
}
