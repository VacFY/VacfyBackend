package com.dev.vacfy.intelligence.domain.model.views;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.DataQuality;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProcedureView;

import java.time.Instant;
import java.util.List;

/** Respuestas de Predictive Intelligence. */
public final class PredictionViews {
    private PredictionViews() { }

    /**
     * Pronóstico actual de un termo (calculado por código, sin IA).
     *
     * @param estimable false = no hay datos suficientes: el riesgo no puede estimarse
     */
    public record PredictionView(String contenedor, String level, String pattern, String cause, Double temperature,
                                 double rangeMin, double rangeMax, String profileName, double slopePerMinute,
                                 double acceleration, Double minutesToLimit, double confidence, int openings,
                                 List<String> factors, boolean estimable, boolean outOfRange, int windowMinutes,
                                 DataQuality quality, Instant computedAt, ProcedureView procedure, String disclaimer) { }

    /**
     * Explicación del pronóstico.
     *
     * @param generatedBy IA o PLANTILLA (sin IA disponible)
     * @param aiMessage   por qué no se usó la IA (null si se usó)
     */
    public record ExplanationView(String contenedor, String generatedBy, String summary, List<String> steps,
                                  boolean requiresSupervisor, String level, Instant forecastComputedAt,
                                  ProcedureView procedure, String model, String promptVersion, String aiMessage,
                                  String disclaimer) { }
}
