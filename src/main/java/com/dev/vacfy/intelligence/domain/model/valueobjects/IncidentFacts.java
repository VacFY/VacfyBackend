package com.dev.vacfy.intelligence.domain.model.valueobjects;

import java.time.Instant;
import java.util.List;

/**
 * Hechos de un incidente calculados por código a partir de las lecturas guardadas y los lotes del termo.
 *
 * @param ongoing           la alerta sigue abierta (endedAt = momento del cálculo)
 * @param minutesOutOfRange minutos con lecturas fuera del rango del termo (cada intervalo cuenta como máximo gapSeconds)
 * @param lastBefore        última lectura antes del inicio (contexto), null si no hay
 */
public record IncidentFacts(Instant startedAt, Instant endedAt, boolean ongoing, double rangeMin, double rangeMax,
                            int points, Double min, Instant minAt, Double max, Instant maxAt, Double avg,
                            double minutesOutOfRange, Instant firstOutAt, List<Gap> gaps, long maxGapSeconds,
                            long gapThresholdSeconds, Reading lastBefore, Reading firstAfter,
                            List<LotExposure> lots) {

    public record Reading(double temperature, Instant at) { }

    public record Gap(Instant from, Instant to, long seconds) { }

    /**
     * Lote que estuvo en el termo durante el incidente (potencialmente expuesto).
     *
     * @param lotRangeExceeded la temperatura salió del rango de conservación de su vacuna
     * @param sensitiveToCause la vacuna es sensible a la congelación (incidente de frío) o al calor (incidente de calor)
     */
    public record LotExposure(Long lotId, String vaccine, String lotNumber, String expiryDate, Instant registeredAt,
                              Instant closedAt, Double lotMin, Double lotMax, boolean lotRangeExceeded,
                              boolean sensitiveToCause) { }

    /** Lote con sus fechas de ingreso y retiro del termo (entrada del cálculo). */
    public record LotWindow(Long lotId, String vaccine, String lotNumber, String expiryDate, Instant registeredAt,
                            Instant closedAt, Double minTemp, Double maxTemp, boolean freezeSensitive, boolean heatSensitive) { }
}
