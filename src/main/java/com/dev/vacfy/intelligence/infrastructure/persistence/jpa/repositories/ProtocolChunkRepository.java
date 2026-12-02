package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.ProtocolChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface ProtocolChunkRepository extends JpaRepository<ProtocolChunk, Long> {

    List<ProtocolChunk> findByDocumentIdOrderByOrdinalAsc(Long documentId);

    @Modifying
    @Transactional
    @Query("delete from ProtocolChunk c where c.documentId = :documentId")
    void deleteByDocumentId(@Param("documentId") Long documentId);

    /**
     * Búsqueda de texto completo en español (Postgres) sobre los protocolos APROBADOS. orQuery = "termo | calor | sol".
     * Devuelve los ids de fragmento ordenados por relevancia.
     */
    @Query(value = """
            select c.id from protocol_chunks c join protocol_documents d on d.id = c.document_id
            where d.status = 'APROBADO'
              and to_tsvector('spanish', coalesce(c.section, '') || ' ' || c.chunk_text) @@ to_tsquery('spanish', :orQuery)
            order by ts_rank(to_tsvector('spanish', coalesce(c.section, '') || ' ' || c.chunk_text), to_tsquery('spanish', :orQuery)) desc
            limit :limit
            """, nativeQuery = true)
    List<Long> searchApproved(@Param("orQuery") String orQuery, @Param("limit") int limit);
}
