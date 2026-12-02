package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.ReadingPoint;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentFacts;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentFacts.LotWindow;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.IncidentCause;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IncidentFactsCalculatorTest {
    private static final Instant START = Instant.parse("2026-12-02T14:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T14:10:00Z");

    private static ReadingPoint at(int secondsFromStart, double t) {
        return new ReadingPoint(t, START.plusSeconds(secondsFromStart));
    }

    @Test
    void computesExtremesMinutesOutOfRangeAndContext() {
        List<ReadingPoint> readings = new ArrayList<>();
        readings.add(at(-120, 6.5));                                   // antes del inicio
        for (int s = 0; s <= 600; s += 30) readings.add(at(s, s < 300 ? 9.0 : 7.0)); // 5 min fuera, luego dentro
        readings.add(at(900, 6.0));                                    // después del fin
        IncidentFacts f = IncidentFactsCalculator.compute(readings, 2, 8, START, END, false, IncidentCause.CALOR, List.of(), 90);

        assertEquals(21, f.points());
        assertEquals(9.0, f.max());
        assertEquals(7.0, f.min());
        assertEquals(5.0, f.minutesOutOfRange());
        assertEquals(START, f.firstOutAt());
        assertTrue(f.gaps().isEmpty());
        assertEquals(6.5, f.lastBefore().temperature());
        assertEquals(6.0, f.firstAfter().temperature());
    }

    @Test
    void reportsMeasurementGapsAndDoesNotCountThemAsOutOfRange() {
        List<ReadingPoint> readings = List.of(at(0, 10.0), at(30, 10.0), at(330, 10.0), at(360, 7.0), at(600, 7.0));
        IncidentFacts f = IncidentFactsCalculator.compute(readings, 2, 8, START, END, false, IncidentCause.CALOR, List.of(), 90);
        // 30 s + 90 s (tope del vacío de 300 s) + 30 s = 150 s fuera de rango
        assertEquals(2.5, f.minutesOutOfRange());
        assertEquals(2, f.gaps().size());
        assertEquals(300, f.gaps().getFirst().seconds());
        assertEquals(300, f.maxGapSeconds());
    }

    @Test
    void noReadingsIsOneBigGap() {
        IncidentFacts f = IncidentFactsCalculator.compute(List.of(), 2, 8, START, END, false, IncidentCause.SIN_DATOS, List.of(), 90);
        assertEquals(0, f.points());
        assertNull(f.max());
        assertEquals(1, f.gaps().size());
        assertEquals(600, f.gaps().getFirst().seconds());
    }

    @Test
    void lotsPresentDuringTheIncidentArePotentiallyExposed() {
        List<ReadingPoint> readings = List.of(at(0, 9.5), at(30, 9.6));
        LotWindow before = new LotWindow(1L, "Pentavalente", "AB1", "2027-12-31", START.minusSeconds(86400), null, 2.0, 8.0, true, false);
        LotWindow removedEarlier = new LotWindow(2L, "SPR", "S1", "2027-03-31", START.minusSeconds(86400), START.minusSeconds(60), 2.0, 8.0, false, true);
        LotWindow addedLater = new LotWindow(3L, "HvB", "H1", "2027-01-31", END.plusSeconds(60), null, 2.0, 8.0, true, false);
        LotWindow heatSensitive = new LotWindow(4L, "Rotavirus", "R1", "2027-05-31", START.plusSeconds(10), null, 2.0, 8.0, false, true);

        IncidentFacts f = IncidentFactsCalculator.compute(readings, 2, 8, START, END, true, IncidentCause.CALOR,
                List.of(before, removedEarlier, addedLater, heatSensitive), 90);

        assertEquals(List.of(1L, 4L), f.lots().stream().map(IncidentFacts.LotExposure::lotId).toList());
        assertTrue(f.lots().getFirst().lotRangeExceeded());
        assertFalse(f.lots().getFirst().sensitiveToCause());
        assertTrue(f.lots().get(1).sensitiveToCause());
    }
}
