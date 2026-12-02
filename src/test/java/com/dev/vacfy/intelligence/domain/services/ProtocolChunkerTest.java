package com.dev.vacfy.intelligence.domain.services;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProtocolChunkerTest {

    @Test
    void splitsBySectionsAndKeepsTheHeading() {
        String content = """
                # Transporte

                El termo se mantiene cerrado durante el traslado.

                Los paquetes fríos se acondicionan antes de usarlos.

                ## Exposición al sol

                Proteja el termo del sol directo.
                """;
        List<ProtocolChunker.Chunk> chunks = ProtocolChunker.split(content);
        assertEquals(2, chunks.size());
        assertEquals("Transporte", chunks.get(0).section());
        assertTrue(chunks.get(0).text().contains("acondicionan"));
        assertEquals("Exposición al sol", chunks.get(1).section());
    }

    @Test
    void longParagraphsAreCut() {
        List<ProtocolChunker.Chunk> chunks = ProtocolChunker.split("a".repeat(2000));
        assertEquals(3, chunks.size());
        assertTrue(chunks.stream().allMatch(c -> c.text().length() <= ProtocolChunker.MAX_CHARS));
    }

    @Test
    void buildsASafeOrQuery() {
        assertEquals("termo | calor | apertura", ProtocolChunker.toOrQuery("¿Termo; calor & apertura? 12 de", 10));
        assertEquals("", ProtocolChunker.toOrQuery("!! 42 ''", 10));
    }
}
