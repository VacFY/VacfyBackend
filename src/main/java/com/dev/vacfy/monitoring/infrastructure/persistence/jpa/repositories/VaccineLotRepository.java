package com.dev.vacfy.monitoring.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.monitoring.domain.model.aggregates.VaccineLot;
import com.dev.vacfy.monitoring.domain.model.valueobjects.LotStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface VaccineLotRepository extends JpaRepository<VaccineLot, Long> {
    List<VaccineLot> findByContenedorAndStatusInOrderByExpiryDateAsc(String contenedor, Collection<LotStatus> statuses);

    List<VaccineLot> findByStatusInOrderByExpiryDateAsc(Collection<LotStatus> statuses);

    List<VaccineLot> findByStatusAndExpiryDateLessThanEqualOrderByExpiryDateAsc(LotStatus status, LocalDate date);

    List<VaccineLot> findByVaccineIdAndStatus(Long vaccineId, LotStatus status);

    /** Lotes que estuvieron en el termo en algún momento del intervalo (ingresaron antes de "to" y no salieron antes de "from"). */
    @Query("select l from VaccineLot l where l.contenedor = :contenedor and l.registeredAt <= :to "
            + "and (l.closedAt is null or l.closedAt >= :from) order by l.registeredAt asc")
    List<VaccineLot> findPresentBetween(@Param("contenedor") String contenedor, @Param("from") Instant from, @Param("to") Instant to);

    boolean existsByVaccineIdAndLotNumberAndContenedorAndStatus(Long vaccineId, String lotNumber, String contenedor, LotStatus status);
}
