package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.Forecast;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.*;
import com.dev.vacfy.intelligence.domain.services.ForecastAdvisoryPolicy.Action;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ForecastAdvisoryPolicyTest {
    private final ForecastAdvisoryPolicy policy = new ForecastAdvisoryPolicy(3, 3);

    private static Forecast forecast(RiskLevel level, ForecastPattern pattern, boolean out) {
        return new Forecast("001", level, null, pattern, 0, 0, null, 0.9, 0, List.of(), "PRE-NORMAL", 15, 6.0, 2, 8, "PAI",
                out, new DataQuality(30, 900, 30), Instant.now());
    }

    private static final Forecast HIGH = forecast(RiskLevel.ALTO, ForecastPattern.CALENTAMIENTO, false);
    private static final Forecast MEDIUM = forecast(RiskLevel.MEDIO, ForecastPattern.CALENTAMIENTO, false);
    private static final Forecast LOW = forecast(RiskLevel.BAJO, ForecastPattern.ESTABLE, false);
    private static final Forecast NO_DATA = forecast(RiskLevel.BAJO, ForecastPattern.SIN_DATOS, false);
    private static final Forecast OUT = forecast(RiskLevel.ALTO, ForecastPattern.CALENTAMIENTO, true);

    @Test
    void opensOnlyAfterThreeHighForecastsInARow() {
        ForecastAdvisoryPolicy.State state = new ForecastAdvisoryPolicy.State();
        state.setAdvisoryOpen(false);
        assertEquals(Action.NONE, policy.next(state, HIGH));
        assertEquals(Action.NONE, policy.next(state, HIGH));
        assertEquals(Action.OPEN, policy.next(state, HIGH));
        state.setAdvisoryOpen(true);
        assertEquals(Action.NONE, policy.next(state, HIGH)); // no se abre dos veces
    }

    @Test
    void aMediumForecastResetsTheStreak() {
        ForecastAdvisoryPolicy.State state = new ForecastAdvisoryPolicy.State();
        state.setAdvisoryOpen(false);
        policy.next(state, HIGH);
        policy.next(state, HIGH);
        assertEquals(Action.NONE, policy.next(state, MEDIUM));
        assertEquals(Action.NONE, policy.next(state, HIGH));
    }

    @Test
    void closesAfterThreeLowOrNoDataForecasts() {
        ForecastAdvisoryPolicy.State state = new ForecastAdvisoryPolicy.State();
        state.setAdvisoryOpen(true);
        assertEquals(Action.NONE, policy.next(state, LOW));
        assertEquals(Action.NONE, policy.next(state, NO_DATA));
        assertEquals(Action.RESOLVE, policy.next(state, LOW));
    }

    @Test
    void outOfRangeLeavesTheAdvisoryToTheTemperatureAlert() {
        ForecastAdvisoryPolicy.State state = new ForecastAdvisoryPolicy.State();
        state.setAdvisoryOpen(true);
        for (int i = 0; i < 5; i++) assertEquals(Action.NONE, policy.next(state, OUT));
    }

    @Test
    void unknownStateAfterRestartStillResolves() {
        ForecastAdvisoryPolicy.State state = new ForecastAdvisoryPolicy.State(); // advisoryOpen = null
        policy.next(state, LOW);
        policy.next(state, LOW);
        assertEquals(Action.RESOLVE, policy.next(state, LOW));
    }
}
