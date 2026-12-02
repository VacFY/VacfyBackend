package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.ReadingPoint;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentFacts;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentFacts.*;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.IncidentCause;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Calcula los hechos de un incidente sin IA: máximos y mínimos, minutos fuera de rango, vacíos de medición y lotes
 * potencialmente expuestos (los que estaban en el termo entre el inicio y el fin del incidente).
 */
public final class IncidentFactsCalculator {
    private IncidentFactsCalculator() { }

    public static IncidentFacts compute(List<ReadingPoint> readings, double rangeMin, double rangeMax, Instant start,
                                        Instant end, boolean ongoing, IncidentCause cause, List<LotWindow> lots,
                                        long gapSeconds) {
        List<ReadingPoint> sorted = readings.stream().sorted(Comparator.comparing(ReadingPoint::at)).toList();
        List<ReadingPoint> window = sorted.stream().filter(p -> !p.at().isBefore(start) && !p.at().isAfter(end)).toList();

        Reading lastBefore = sorted.stream().filter(p -> p.at().isBefore(start)).reduce((a, b) -> b)
                .map(p -> new Reading(p.temperature(), p.at())).orElse(null);
        Reading firstAfter = ongoing ? null : sorted.stream().filter(p -> p.at().isAfter(end)).findFirst()
                .map(p -> new Reading(p.temperature(), p.at())).orElse(null);

        Double min = null, max = null, avg = null;
        Instant minAt = null, maxAt = null, firstOutAt = null;
        double sum = 0;
        for (ReadingPoint p : window) {
            if (min == null || p.temperature() < min) { min = p.temperature(); minAt = p.at(); }
            if (max == null || p.temperature() > max) { max = p.temperature(); maxAt = p.at(); }
            if (firstOutAt == null && isOut(p.temperature(), rangeMin, rangeMax)) firstOutAt = p.at();
            sum += p.temperature();
        }
        if (!window.isEmpty()) avg = Math.round(sum / window.size() * 10) / 10.0;

        double outSeconds = 0;
        List<Gap> gaps = new ArrayList<>();
        long maxGap = 0;
        if (window.isEmpty()) {
            long seconds = Duration.between(start, end).toSeconds();
            if (seconds > gapSeconds) gaps.add(new Gap(start, end, seconds));
            maxGap = seconds;
        } else {
            long lead = Duration.between(start, window.getFirst().at()).toSeconds();
            if (lead > gapSeconds) gaps.add(new Gap(start, window.getFirst().at(), lead));
            maxGap = Math.max(maxGap, lead);
            for (int i = 1; i < window.size(); i++) {
                ReadingPoint a = window.get(i - 1);
                ReadingPoint b = window.get(i);
                long dt = Duration.between(a.at(), b.at()).toSeconds();
                maxGap = Math.max(maxGap, dt);
                if (dt > gapSeconds) gaps.add(new Gap(a.at(), b.at(), dt));
                if (isOut(a.temperature(), rangeMin, rangeMax)) outSeconds += Math.min(dt, gapSeconds);
            }
            long tail = Duration.between(window.getLast().at(), end).toSeconds();
            if (!ongoing && tail > gapSeconds) gaps.add(new Gap(window.getLast().at(), end, tail));
            if (!ongoing) maxGap = Math.max(maxGap, tail);
        }

        List<LotExposure> exposures = new ArrayList<>();
        for (LotWindow lot : lots) {
            boolean present = !lot.registeredAt().isAfter(end) && (lot.closedAt() == null || !lot.closedAt().isBefore(start));
            if (!present) continue;
            boolean exceeded = (max != null && lot.maxTemp() != null && max > lot.maxTemp())
                    || (min != null && lot.minTemp() != null && min < lot.minTemp());
            boolean sensitive = (cause == IncidentCause.FRIO && lot.freezeSensitive())
                    || (cause == IncidentCause.CALOR && lot.heatSensitive());
            exposures.add(new LotExposure(lot.lotId(), lot.vaccine(), lot.lotNumber(), lot.expiryDate(), lot.registeredAt(),
                    lot.closedAt(), lot.minTemp(), lot.maxTemp(), exceeded, sensitive));
        }

        return new IncidentFacts(start, end, ongoing, rangeMin, rangeMax, window.size(), min, minAt, max, maxAt, avg,
                Math.round(outSeconds / 60.0 * 10) / 10.0, firstOutAt, gaps, maxGap, gapSeconds, lastBefore, firstAfter,
                exposures);
    }

    private static boolean isOut(double t, double min, double max) {
        return t < min || t > max;
    }
}
