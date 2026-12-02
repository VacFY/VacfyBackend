package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.ReportVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReportVersionRepository extends JpaRepository<ReportVersion, Long> {
    Optional<ReportVersion> findByReportIdAndVersion(Long reportId, Integer version);

    List<ReportVersion> findByReportIdOrderByVersionDesc(Long reportId);
}
