package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.Forecast;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntToDoubleFunction;

import static org.junit.jupiter.api.Assertions.*;

class PredictiveEngineTest {
    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");
    private static final ForecastRange PAI = ForecastRange.of(2.0, 8.0, true, false, "PAI estándar 2–8 °C");
    private final PredictiveEngine engine = new PredictiveEngine(PredictSettings.defaults());

    /** Lecturas cada stepSeconds durante los últimos minutes minutos; temperature(i) da la i-ésima. */
    private static List<ReadingPoint> series(int minutes, int stepSeconds, IntToDoubleFunction temperature) {
        List<ReadingPoint> points = new ArrayList<>();
        int count = minutes * 60 / stepSeconds;
        for (int i = 0; i <= count; i++) {
            points.add(new ReadingPoint(temperature.applyAsDouble(i), NOW.minusSeconds((long) (count - i) * stepSeconds)));
        }
        return points;
    }

    @Test
    void fewReadingsCannotBeEstimated() {
        Forecast f = engine.forecast("001", series(1, 20, i -> 5.0), PAI, NOW);
        assertFalse(f.estimable());
        assertEquals(ForecastPattern.SIN_DATOS, f.pattern());
        assertEquals(PreventiveProcedures.SIN_DATOS, f.procedureCode());
        assertTrue(f.factors().getFirst().contains("no puede estimarse"));
    }

    @Test
    void readingsCoveringTooLittleTimeCannotBeEstimated() {
        Forecast f = engine.forecast("001", series(1, 5, i -> 5.0), PAI, NOW);
        assertFalse(f.estimable());
    }

    @Test
    void readingsOutsideTheWindowAreIgnored() {
        List<ReadingPoint> old = new ArrayList<>();
        for (int i = 0; i < 30; i++) old.add(new ReadingPoint(5.0, NOW.minusSeconds(3600 + i * 30L)));
        assertFalse(engine.forecast("001", old, PAI, NOW).estimable());
    }

    @Test
    void steadyWarmingWarnsBeforeTheExcursion() {
        // Igual que la demostración del móvil: sube 0,17 °C/min y aún está dentro del rango
        Forecast f = engine.forecast("001", series(15, 5, i -> 4.5 + 0.17 * i * 5 / 60.0), PAI, NOW);
        assertTrue(f.estimable());
        assertFalse(f.outOfRange());
        assertEquals(RiskLevel.ALTO, f.level());
        assertEquals(ThermalCause.CALOR, f.cause());
        assertEquals(ForecastPattern.CALENTAMIENTO, f.pattern());
        assertNotNull(f.minutesToLimit());
        assertTrue(f.minutesToLimit() > 3 && f.minutesToLimit() < 10, "minutos al límite: " + f.minutesToLimit());
        assertTrue(f.confidence() > 0.9);
        assertEquals(PreventiveProcedures.CALOR, f.procedureCode());
    }

    @Test
    void stableTemperatureIsLowRisk() {
        Forecast f = engine.forecast("001", series(15, 30, i -> 5.0 + (i % 2 == 0 ? 0.02 : -0.02)), PAI, NOW);
        assertEquals(RiskLevel.BAJO, f.level());
        assertEquals(ForecastPattern.ESTABLE, f.pattern());
        assertNull(f.minutesToLimit());
        assertNull(f.cause());
        assertEquals(PreventiveProcedures.NORMAL, f.procedureCode());
    }

    @Test
    void coolingTowardsFreezingPointsToColdProcedure() {
        Forecast f = engine.forecast("001", series(15, 10, i -> 4.0 - 0.1 * i * 10 / 60.0), PAI, NOW);
        assertEquals(ThermalCause.FRIO, f.cause());
        assertEquals(ForecastPattern.ENFRIAMIENTO, f.pattern());
        assertNotEquals(RiskLevel.BAJO, f.level());
        assertEquals(PreventiveProcedures.FRIO, f.procedureCode());
    }

    @Test
    void alreadyOutOfRangeIsHighWithZeroMinutes() {
        Forecast f = engine.forecast("001", series(15, 30, i -> 9.0), PAI, NOW);
        assertTrue(f.outOfRange());
        assertEquals(RiskLevel.ALTO, f.level());
        assertEquals(0.0, f.minutesToLimit());
        assertTrue(f.factors().getFirst().contains("fuera del rango"));
    }

    @Test
    void repeatedOscillationsNearTheLimitLookLikeOpenings() {
        // Cerca del máximo, con subidas y bajadas de 0,5 °C (aperturas del termo)
        Forecast f = engine.forecast("001", series(15, 30, i -> 7.4 + (i % 4 < 2 ? 0.0 : 0.5)), PAI, NOW);
        assertTrue(f.openings() >= 2, "aperturas: " + f.openings());
        assertEquals(ForecastPattern.OSCILACION, f.pattern());
        assertEquals(RiskLevel.ALTO, f.level());
    }

    @Test
    void weakEvidenceIsNeverHighWhileInRange() {
        // 7 lecturas con mucho ruido: aunque la pendiente apunte al límite, la confianza es baja
        double[] noisy = {6.0, 7.2, 5.9, 7.4, 6.1, 7.5, 6.6};
        List<ReadingPoint> points = new ArrayList<>();
        for (int i = 0; i < noisy.length; i++) points.add(new ReadingPoint(noisy[i], NOW.minusSeconds((noisy.length - 1 - i) * 30L)));
        Forecast f = engine.forecast("001", points, PAI, NOW);
        assertTrue(f.estimable());
        assertTrue(f.confidence() < 0.35, "confianza: " + f.confidence());
        assertNotEquals(RiskLevel.ALTO, f.level());
    }
}
