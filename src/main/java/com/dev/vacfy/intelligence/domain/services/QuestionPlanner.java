package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.FactKey;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.AnswerType;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.IncidentCause;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.QuestionOrigin;

import java.text.Normalizer;
import java.util.*;

/**
 * Reglas de las preguntas: cada dato de FactKey se pregunta una sola vez, la IA solo puede proponer datos de la lista
 * cerrada y, sin IA, se usa el banco fijo en el orden de FactKey. También normaliza las respuestas.
 */
public final class QuestionPlanner {
    public static final int MAX_TEXT_ANSWER = 500;

    public record QuestionDraft(FactKey factKey, String text, AnswerType type, List<String> options, String reason,
                                QuestionOrigin origin) { }

    /** Pregunta tal como la propone la IA (sin validar). */
    public record SuggestedQuestion(String factKey, String text, String type, List<String> options, String reason) { }

    private QuestionPlanner() { }

    /** Preguntas del banco fijo que aplican a la causa y aún no se hicieron. */
    public static List<QuestionDraft> fromBank(IncidentCause cause, Set<FactKey> used, int limit) {
        List<QuestionDraft> drafts = new ArrayList<>();
        for (FactKey key : FactKey.values()) {
            if (drafts.size() >= limit) break;
            if (key == FactKey.OTRO || used.contains(key) || !key.appliesTo(cause)) continue;
            drafts.add(new QuestionDraft(key, key.question(), key.answerType(), key.options(), null, QuestionOrigin.BANCO));
        }
        return drafts;
    }

    /** Filtra las preguntas de la IA: dato válido y no repetido, texto razonable, sin decisiones clínicas. */
    public static List<QuestionDraft> acceptSuggested(List<SuggestedQuestion> suggested, Set<FactKey> used, int limit) {
        List<QuestionDraft> accepted = new ArrayList<>();
        Set<FactKey> taken = EnumSet.noneOf(FactKey.class);
        taken.addAll(used);
        if (suggested == null) return accepted;
        for (SuggestedQuestion s : suggested) {
            if (accepted.size() >= limit) break;
            Optional<FactKey> key = FactKey.fromKey(s.factKey());
            if (key.isEmpty() || taken.contains(key.get())) continue;
            String text = s.text() == null ? "" : s.text().strip();
            if (text.length() < 5 || text.length() > 300 || ClinicalDecisionGuard.violates(text)) continue;
            AnswerType type;
            try {
                type = AnswerType.valueOf(String.valueOf(s.type()).trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                continue;
            }
            List<String> options = List.of();
            if (type == AnswerType.OPCION) {
                options = s.options() == null ? List.of() : s.options().stream()
                        .filter(o -> o != null && !o.isBlank() && o.length() <= 60).map(String::strip).distinct().limit(6).toList();
                if (options.size() < 2) continue;
            }
            String reason = s.reason() == null || s.reason().isBlank() ? null
                    : s.reason().strip().substring(0, Math.min(300, s.reason().strip().length()));
            accepted.add(new QuestionDraft(key.get(), text, type, options, reason, QuestionOrigin.IA));
            taken.add(key.get());
        }
        return accepted;
    }

    /**
     * Normaliza una respuesta. SI_NO acepta sí/no/no sé (con o sin tilde); OPCION exige una de las opciones;
     * TEXTO hasta 500 caracteres.
     */
    public static String normalizeAnswer(AnswerType type, List<String> options, String raw) {
        String value = raw == null ? "" : raw.strip();
        if (value.isEmpty()) throw new IllegalArgumentException("La respuesta está vacía.");
        return switch (type) {
            case SI_NO -> switch (fold(value)) {
                case "si", "s", "yes" -> "Sí";
                case "no", "n" -> "No";
                case "no se", "nose", "no_se", "no sabe", "desconocido" -> "No sé";
                default -> throw new IllegalArgumentException("Responda Sí, No o No sé.");
            };
            case OPCION -> options.stream().filter(o -> fold(o).equals(fold(value))).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Elija una de las opciones: " + String.join(", ", options) + "."));
            case TEXTO -> {
                if (value.length() > MAX_TEXT_ANSWER) {
                    throw new IllegalArgumentException("La respuesta admite hasta " + MAX_TEXT_ANSWER + " caracteres.");
                }
                yield value;
            }
        };
    }

    /** true si la respuesta no aporta el dato ("No sé"). */
    public static boolean isUnknown(String normalized) {
        return normalized != null && fold(normalized).equals("no se");
    }

    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip();
    }
}
