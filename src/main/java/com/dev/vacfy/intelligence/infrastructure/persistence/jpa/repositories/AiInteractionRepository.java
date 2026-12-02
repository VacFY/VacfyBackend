package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.AiInteraction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;

@Repository
public interface AiInteractionRepository extends JpaRepository<AiInteraction, Long> {

    /** Tokens de entrada facturados desde una fecha (para el presupuesto). */
    @Query("select coalesce(sum(i.inputTokens), 0) from AiInteraction i where i.createdAt >= :since")
    Long sumInputTokensSince(@Param("since") Instant since);

    /** Tokens de salida (incluye el razonamiento del modelo) desde una fecha. */
    @Query("select coalesce(sum(i.outputTokens), 0) from AiInteraction i where i.createdAt >= :since")
    Long sumOutputTokensSince(@Param("since") Instant since);
}
