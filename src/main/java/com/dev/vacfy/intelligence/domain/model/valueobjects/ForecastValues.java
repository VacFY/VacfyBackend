package com.dev.vacfy.intelligence.domain.model.valueobjects;

import java.time.Instant;

/** Tipos simples del pronóstico térmico. */
public final class ForecastValues {
    private ForecastValues() { }

    /** Nivel de riesgo operativo (no es una probabilidad). */
    public enum RiskLevel { BAJO, MEDIO, ALTO }

    /** Patrón de la serie en la ventana reciente. SIN_DATOS = el riesgo no puede estimarse. */
    public enum ForecastPattern { CALENTAMIENTO, ENFRIAMIENTO, OSCILACION, ESTABLE, SIN_DATOS }

    /** Hacia qué límite va la temperatura. */
    public enum ThermalCause { CALOR, FRIO }

    /** Una lectura válida del sensor. */
    public record ReadingPoint(double temperature, Instant at) { }

    /**
     * Rango del termo y márgenes de precaución: la temperatura "está cerca" del límite si está a menos del
     * margen. Igual que en la app móvil: 1 °C si la vacuna es sensible a ese lado, 0,5 °C si no.
     */
    public record ForecastRange(double min, double max, double coldMargin, double heatMargin, String profileName) {
        public static ForecastRange of(double min, double max, boolean freezeSensitive, boolean heatSensitive, String profileName) {
            return new ForecastRange(min, max, freezeSensitive ? 1.0 : 0.5, heatSensitive ? 1.0 : 0.5, profileName);
        }

        public boolean isOut(double temperature) {
            return temperature < min || temperature > max;
        }
    }

    /** Umbrales del motor (vacty.intelligence.predict.*). Los valores por defecto son los de la app móvil. */
    public record PredictSettings(int windowMinutes, int minPoints, int minSpanSeconds, double changeThreshold,
                                  double minSlope, double fastCrossMinutes, double mediumCrossMinutes,
                                  double minConfidenceFast, double minConfidenceHigh) {
        public PredictSettings {
            if (windowMinutes < 1) throw new IllegalArgumentException("windowMinutes >= 1");
            if (minPoints < 3) throw new IllegalArgumentException("minPoints >= 3");
            if (minSlope <= 0) throw new IllegalArgumentException("minSlope > 0");
        }

        public static PredictSettings defaults() {
            return new PredictSettings(15, 6, 120, 0.12, 0.04, 10, 25, 0.35, 0.3);
        }
    }

    /** Calidad de los datos usados para el pronóstico. */
    public record DataQuality(int points, long spanSeconds, long maxGapSeconds) { }
}
