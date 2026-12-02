package com.dev.vacfy.intelligence.domain.services;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Segunda barrera (la primera es el prompt): detecta textos que deciden sobre el uso o el descarte de vacunas,
 * algo que la IA nunca debe hacer. Es conservadora: ante la duda, el texto se rechaza y se usa la plantilla.
 */
public final class ClinicalDecisionGuard {
    private static final List<Pattern> PATTERNS = List.of(
            // "las vacunas son seguras", "está apta"
            Pattern.compile("\\b(es|son|esta|estan|sigue|siguen|resulta|resultan)\\s+(siendo\\s+)?(segura|seguras|seguro|seguros|apta|aptas|apto|aptos|viable|viables|utilizable|utilizables|valida|validas)\\b"),
            // "pueden usarse", "se puede aplicar"
            Pattern.compile("\\b(se\\s+)?(puede|pueden|podra|podran)\\s+(usar|usarse|utilizar|utilizarse|aplicar|aplicarse|administrar|administrarse|seguir\\s+usando)\\b"),
            // "deben descartarse", "hay que desechar"
            Pattern.compile("\\b(se\\s+)?(debe|deben|debera|deberan|hay\\s+que|tiene\\s+que|tienen\\s+que)\\s+(descartar|descartarse|desechar|desecharse|eliminar|eliminarse|inutilizar)\\b"),
            // imperativos: "descártelas", "deseche el lote"
            Pattern.compile("\\b(descartelas|descartelos|descartela|descartelo|descarte\\s+(las|los|el|la)\\s+(vacuna|vacunas|lote|lotes|frasco|frascos|dosis)|deseche)\\b"),
            Pattern.compile("\\ben\\s+buen\\s+estado\\b"),
            Pattern.compile("\\bno\\s+(sufrieron|sufrio|hubo)\\s+(dano|danos|perdida\\s+de\\s+potencia)\\b"));

    private ClinicalDecisionGuard() { }

    /** true si el texto parece decidir el uso o descarte de vacunas. */
    public static boolean violates(String text) {
        if (text == null || text.isBlank()) return false;
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        return PATTERNS.stream().anyMatch(p -> p.matcher(normalized).find());
    }

    public static void require(String text, String field) {
        if (violates(text)) {
            throw new IllegalArgumentException(field + " decide sobre el uso o descarte de vacunas");
        }
    }
}
