package com.dev.vacfy.intelligence.domain.services;

import java.util.ArrayList;
import java.util.List;

/**
 * Divide un protocolo en fragmentos para la búsqueda: por títulos de markdown (#, ##, …) y, dentro de cada
 * sección, por párrafos hasta ~900 caracteres. Cada fragmento conserva el título de su sección.
 */
public final class ProtocolChunker {
    public static final int MAX_CHARS = 900;

    public record Chunk(String section, String text) { }

    private ProtocolChunker() { }

    public static List<Chunk> split(String content) {
        List<Chunk> chunks = new ArrayList<>();
        if (content == null || content.isBlank()) return chunks;
        String section = null;
        StringBuilder current = new StringBuilder();
        for (String paragraph : content.replace("\r\n", "\n").split("\n\\s*\n")) {
            String p = paragraph.strip();
            if (p.isEmpty()) continue;
            if (p.startsWith("#")) {
                int newline = p.indexOf('\n');
                String heading = (newline < 0 ? p : p.substring(0, newline)).replaceFirst("^#+\\s*", "").strip();
                flush(chunks, section, current);
                section = heading.length() > 200 ? heading.substring(0, 200) : heading;
                if (newline < 0) continue;
                p = p.substring(newline + 1).strip();
                if (p.isEmpty()) continue;
            }
            if (current.length() > 0 && current.length() + p.length() + 2 > MAX_CHARS) flush(chunks, section, current);
            if (p.length() > MAX_CHARS) {
                for (int i = 0; i < p.length(); i += MAX_CHARS) {
                    chunks.add(new Chunk(section, p.substring(i, Math.min(p.length(), i + MAX_CHARS))));
                }
                continue;
            }
            if (current.length() > 0) current.append("\n\n");
            current.append(p);
        }
        flush(chunks, section, current);
        return chunks;
    }

    private static void flush(List<Chunk> chunks, String section, StringBuilder current) {
        if (current.length() == 0) return;
        chunks.add(new Chunk(section, current.toString()));
        current.setLength(0);
    }

    /** Palabras de búsqueda (letras, 3+ caracteres) unidas con OR para to_tsquery('spanish', …). */
    public static String toOrQuery(String text, int maxTerms) {
        if (text == null) return "";
        List<String> terms = new ArrayList<>();
        for (String word : text.toLowerCase().split("[^\\p{L}]+")) {
            if (word.length() >= 3 && !terms.contains(word)) terms.add(word);
            if (terms.size() >= maxTerms) break;
        }
        return String.join(" | ", terms);
    }
}
