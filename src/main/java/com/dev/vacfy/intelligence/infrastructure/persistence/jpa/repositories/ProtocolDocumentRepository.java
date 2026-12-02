package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.ProtocolDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProtocolDocumentRepository extends JpaRepository<ProtocolDocument, Long> {
    Optional<ProtocolDocument> findFirstByCodeOrderByVersionDesc(String code);

    Optional<ProtocolDocument> findFirstByCodeAndStatus(String code, ProtocolDocument.Status status);

    List<ProtocolDocument> findAllByOrderByCodeAscVersionDesc();

    boolean existsByCode(String code);
}
