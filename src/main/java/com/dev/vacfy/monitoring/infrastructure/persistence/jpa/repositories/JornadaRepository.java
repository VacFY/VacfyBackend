package com.dev.vacfy.monitoring.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.monitoring.domain.model.aggregates.Jornada;
import com.dev.vacfy.monitoring.domain.model.valueobjects.JornadaStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface JornadaRepository extends JpaRepository<Jornada, Long> {
    Optional<Jornada> findFirstByContenedorAndStatus(String contenedor, JornadaStatus status);

    List<Jornada> findTop100ByContenedorOrderByStartedAtDesc(String contenedor);

    List<Jornada> findTop100ByContenedorInOrderByStartedAtDesc(Collection<String> contenedores);

    List<Jornada> findTop100ByOrderByStartedAtDesc();
}
