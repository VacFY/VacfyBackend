package com.dev.vacfy.intelligence.domain.model.valueobjects;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.*;

import java.time.Instant;
import java.util.List;

/**
 * Resultado del motor de pronóstico (código determinístico, sin IA).
 *
 * @param slopePerMinute    °C por minuto en la ventana reciente
 * @param acceleration      cambio de pendiente entre la primera y la segunda mitad de la ventana
 * @param minutesToLimit    minutos hasta cruzar el límite si la tendencia se mantiene; 0 si ya está fuera; null si no aplica
 * @param confidence        0..1: cuánta evidencia respalda el pronóstico
 * @param openings          oscilaciones compatibles con aperturas del termo
 * @param procedureCode     procedimiento preventivo sugerido (catálogo versionado de protocolos)
 */
public record Forecast(String contenedor, RiskLevel level, ThermalCause cause, ForecastPattern pattern,
                       double slopePerMinute, double acceleration, Double minutesToLimit, double confidence,
                       int openings, List<String> factors, String procedureCode, int windowMinutes,
                       Double temperature, double rangeMin, double rangeMax, String profileName,
                       boolean outOfRange, DataQuality quality, Instant computedAt) {

    public Forecast {
        factors = factors == null ? List.of() : List.copyOf(factors);
    }

    /** false = no hay datos suficientes: el riesgo no puede estimarse. */
    public boolean estimable() {
        return pattern != ForecastPattern.SIN_DATOS;
    }
}
