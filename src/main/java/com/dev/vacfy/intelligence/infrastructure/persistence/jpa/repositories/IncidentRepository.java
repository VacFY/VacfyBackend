package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.Incident;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface IncidentRepository extends JpaRepository<Incident, Long> {
    Optional<Incident> findByAlertId(Long alertId);

    List<Incident> findTop100ByContenedorOrderByCreatedAtDesc(String contenedor);

    List<Incident> findTop100ByContenedorInOrderByCreatedAtDesc(Collection<String> contenedores);

    List<Incident> findTop100ByOrderByCreatedAtDesc();

    /** Incidentes del termo que se cruzan con el periodo (para los informes). */
    @Query("select i from Incident i where i.contenedor = :contenedor and i.startedAt <= :to "
            + "and (i.endedAt is null or i.endedAt >= :from) order by i.startedAt asc")
    List<Incident> findOverlapping(@Param("contenedor") String contenedor, @Param("from") Instant from, @Param("to") Instant to);
}
