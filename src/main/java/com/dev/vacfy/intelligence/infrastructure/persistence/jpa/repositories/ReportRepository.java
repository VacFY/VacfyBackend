package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.Report;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ReportRepository extends JpaRepository<Report, Long> {
    List<Report> findTop100ByContenedorOrderByCreatedAtDesc(String contenedor);

    List<Report> findTop100ByContenedorInOrderByCreatedAtDesc(Collection<String> contenedores);

    List<Report> findTop100ByOrderByCreatedAtDesc();
}
