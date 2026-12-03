package com.dev.vacfy.intelligence.domain.model.aggregates;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.ForecastPattern;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.RiskLevel;
import jakarta.persistence.Column;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lo que PredictService guarda en forecast_events tiene que caber en sus columnas. */
class ForecastEventTest {

    private static int length(String field) throws NoSuchFieldException {
        return ForecastEvent.class.getDeclaredField(field).getAnnotation(Column.class).length();
    }

    @Test
    void everyLevelFitsItsColumns() throws NoSuchFieldException {
        int longest = Stream.concat(Arrays.stream(RiskLevel.values()).map(Enum::name), Stream.of("SIN_DATOS"))
                .mapToInt(String::length).max().orElseThrow();
        assertTrue(length("level") >= longest, "level");
        assertTrue(length("previousLevel") >= longest, "previousLevel");
    }

    @Test
    void everyPatternFitsItsColumn() throws NoSuchFieldException {
        int longest = Arrays.stream(ForecastPattern.values()).mapToInt(p -> p.name().length()).max().orElseThrow();
        assertTrue(length("pattern") >= longest);
    }
}
