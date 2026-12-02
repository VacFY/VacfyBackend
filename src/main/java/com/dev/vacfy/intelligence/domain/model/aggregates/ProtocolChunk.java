package com.dev.vacfy.intelligence.domain.model.aggregates;

import jakarta.persistence.*;
import lombok.Getter;

/** Fragmento de un protocolo (una sección o un párrafo), unidad de búsqueda para el RAG. */
@Entity
@Table(name = "protocol_chunks", indexes = @Index(name = "idx_protocol_chunks_document", columnList = "document_id"))
@Getter
public class ProtocolChunk {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "document_id", nullable = false)
    private Long documentId;

    @Column(nullable = false)
    private Integer ordinal;

    @Column(length = 200)
    private String section;

    @Column(name = "chunk_text", nullable = false, columnDefinition = "text")
    private String text;

    protected ProtocolChunk() { }

    public ProtocolChunk(Long documentId, int ordinal, String section, String text) {
        this.documentId = documentId;
        this.ordinal = ordinal;
        this.section = section;
        this.text = text;
    }
}
