package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.ForecastEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface ForecastEventRepository extends JpaRepository<ForecastEvent, Long> {
    List<ForecastEvent> findTop500ByContenedorAndAtBetweenOrderByAtAsc(String contenedor, Instant from, Instant to);
}
