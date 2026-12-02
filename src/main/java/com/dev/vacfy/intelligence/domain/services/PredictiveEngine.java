package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.Forecast;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.*;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * VacTy Predict: modelo estadístico sin IA generativa. Es el mismo algoritmo de la app móvil (predecir.ts):
 * regresión lineal sobre la ventana reciente, R², aceleración, oscilaciones compatibles con aperturas y minutos
 * hasta el límite si la tendencia se mantiene. No promete tiempos de conservación ni garantiza una excursión.
 */
public class PredictiveEngine {
    static final Locale ES = Locale.forLanguageTag("es");

    private final PredictSettings settings;

    public PredictiveEngine(PredictSettings settings) {
        this.settings = settings;
    }

    public PredictSettings getSettings() {
        return settings;
    }

    public Forecast forecast(String contenedor, List<ReadingPoint> history, ForecastRange range, Instant now) {
        Instant from = now.minus(Duration.ofMinutes(settings.windowMinutes()));
        List<ReadingPoint> points = history.stream()
                .filter(p -> Double.isFinite(p.temperature()) && !p.at().isBefore(from) && !p.at().isAfter(now))
                .sorted(Comparator.comparing(ReadingPoint::at))
                .toList();
        DataQuality quality = quality(points);

        if (points.size() < settings.minPoints()) {
            return noData(contenedor, points, range, quality, now, String.format(ES,
                    "Menos de %d lecturas en los últimos %d min: el riesgo no puede estimarse.",
                    settings.minPoints(), settings.windowMinutes()));
        }
        if (quality.spanSeconds() < settings.minSpanSeconds()) {
            return noData(contenedor, points, range, quality, now,
                    "Las lecturas abarcan muy poco tiempo para estimar una tendencia: el riesgo no puede estimarse.");
        }

        Instant t0 = points.getFirst().at();
        List<double[]> xy = points.stream()
                .map(p -> new double[]{Duration.between(t0, p.at()).toMillis() / 60_000.0, p.temperature()})
                .toList();
        Regression all = regression(xy);
        double slope = all.slope();

        int half = Math.max(2, xy.size() / 2);
        double firstSlope = regression(xy.subList(0, half)).slope();
        double secondSlope = regression(xy.subList(half, xy.size())).slope();
        double acceleration = secondSlope - firstSlope;

        int openings = countOpenings(points);
        double temperature = points.getLast().temperature();
        boolean out = range.isOut(temperature);
        ThermalCause cause = out
                ? (temperature < range.min() ? ThermalCause.FRIO : ThermalCause.CALOR)
                : slope > settings.minSlope() ? ThermalCause.CALOR
                : slope < -settings.minSlope() ? ThermalCause.FRIO
                : null;

        Double minutesToLimit = null;
        if (out) {
            minutesToLimit = 0.0;
        } else if (slope > settings.minSlope() && temperature <= range.max()) {
            minutesToLimit = (range.max() - temperature) / slope;
        } else if (slope < -settings.minSlope() && temperature >= range.min()) {
            minutesToLimit = (temperature - range.min()) / -slope;
        }
        if (minutesToLimit != null && (!Double.isFinite(minutesToLimit) || minutesToLimit < 0)) minutesToLimit = null;

        ForecastPattern pattern = Math.abs(slope) >= settings.minSlope()
                ? (slope > 0 ? ForecastPattern.CALENTAMIENTO : ForecastPattern.ENFRIAMIENTO)
                : openings >= 1 ? ForecastPattern.OSCILACION : ForecastPattern.ESTABLE;

        double samples = Math.min(1.0, points.size() / 16.0);
        double confidence = pattern == ForecastPattern.OSCILACION
                ? Math.min(1.0, 0.35 + 0.5 * samples)
                : Math.min(1.0, samples * (0.3 + 0.7 * all.r2()));

        boolean near = temperature < range.min() + range.coldMargin() || temperature > range.max() - range.heatMargin();
        boolean fastCross = minutesToLimit != null && minutesToLimit <= settings.fastCrossMinutes()
                && confidence >= settings.minConfidenceFast();
        boolean mediumCross = minutesToLimit != null && minutesToLimit <= settings.mediumCrossMinutes();
        boolean oscillationRisk = openings >= 2 && (near || Math.abs(slope) >= settings.minSlope());

        RiskLevel level = RiskLevel.BAJO;
        if (out || fastCross || (oscillationRisk && near)) level = RiskLevel.ALTO;
        else if (mediumCross || near || oscillationRisk) level = RiskLevel.MEDIO;
        // Sin evidencia suficiente no se marca ALTO, salvo que ya esté fuera de rango
        if (level == RiskLevel.ALTO && !out && confidence < settings.minConfidenceHigh()) level = RiskLevel.MEDIO;

        List<String> factors = new ArrayList<>();
        if (out) {
            factors.add(String.format(ES, "Temperatura %.1f °C fuera del rango %.1f – %.1f °C.", temperature, range.min(), range.max()));
        } else {
            double toMax = range.max() - temperature;
            double toMin = temperature - range.min();
            double distance = Math.min(toMax, toMin);
            if (distance <= 2) {
                factors.add(String.format(ES, "A %.1f °C del límite %s.", Math.max(0, distance), toMax <= toMin ? "superior" : "inferior"));
            }
        }
        if (Math.abs(slope) >= 0.02) {
            factors.add(String.format(ES, "Tendencia %s%.2f °C/min en %d min.", slope > 0 ? "+" : "", slope, settings.windowMinutes()));
        }
        if (Math.abs(acceleration) >= 0.08) {
            factors.add(acceleration > 0 ? "El calentamiento se está acelerando." : "El enfriamiento se está acelerando o el calentamiento se frena.");
        }
        if (openings >= 1) {
            factors.add(String.format(ES, "%d oscilación(es) compatible(s) con aperturas del termo.", openings));
        }
        factors.add(String.format(ES, "Confianza %d%% con %d lecturas.", Math.round(confidence * 100), points.size()));

        String procedure = procedureFor(pattern, cause, level, openings);
        return new Forecast(contenedor, level, cause, pattern, slope, acceleration, minutesToLimit, confidence, openings,
                factors.size() > 4 ? factors.subList(0, 4) : factors, procedure, settings.windowMinutes(), temperature,
                range.min(), range.max(), range.profileName(), out, quality, now);
    }

    /** Mismo orden de prioridad que la app móvil. */
    static String procedureFor(ForecastPattern pattern, ThermalCause cause, RiskLevel level, int openings) {
        if (pattern == ForecastPattern.SIN_DATOS) return PreventiveProcedures.SIN_DATOS;
        if (cause == ThermalCause.FRIO && level != RiskLevel.BAJO) return PreventiveProcedures.FRIO;
        if (cause == ThermalCause.CALOR && level != RiskLevel.BAJO) return PreventiveProcedures.CALOR;
        if (openings >= 2) return PreventiveProcedures.APERTURAS;
        return PreventiveProcedures.NORMAL;
    }

    private Forecast noData(String contenedor, List<ReadingPoint> points, ForecastRange range, DataQuality quality,
                            Instant now, String reason) {
        Double temperature = points.isEmpty() ? null : points.getLast().temperature();
        return new Forecast(contenedor, RiskLevel.BAJO, null, ForecastPattern.SIN_DATOS, 0, 0, null, 0, 0,
                List.of(reason), PreventiveProcedures.SIN_DATOS, settings.windowMinutes(), temperature,
                range.min(), range.max(), range.profileName(), temperature != null && range.isOut(temperature), quality, now);
    }

    // Cada apertura produce una subida y una bajada: dos cambios de signo.
    private int countOpenings(List<ReadingPoint> points) {
        int changes = 0;
        int previousSign = 0;
        for (int i = 1; i < points.size(); i++) {
            double delta = points.get(i).temperature() - points.get(i - 1).temperature();
            if (Math.abs(delta) < settings.changeThreshold()) continue;
            int sign = (int) Math.signum(delta);
            if (previousSign != 0 && sign != previousSign) changes++;
            previousSign = sign;
        }
        return changes / 2;
    }

    private static DataQuality quality(List<ReadingPoint> points) {
        if (points.size() < 2) return new DataQuality(points.size(), 0, 0);
        long maxGap = 0;
        for (int i = 1; i < points.size(); i++) {
            maxGap = Math.max(maxGap, Duration.between(points.get(i - 1).at(), points.get(i).at()).toSeconds());
        }
        long span = Duration.between(points.getFirst().at(), points.getLast().at()).toSeconds();
        return new DataQuality(points.size(), span, maxGap);
    }

    record Regression(double slope, double r2) { }

    static Regression regression(List<double[]> points) {
        int n = points.size();
        if (n < 2) return new Regression(0, 0);
        double sx = 0, sy = 0, sxx = 0, sxy = 0, syy = 0;
        for (double[] p : points) {
            sx += p[0];
            sy += p[1];
            sxx += p[0] * p[0];
            sxy += p[0] * p[1];
            syy += p[1] * p[1];
        }
        double cov = sxy - (sx * sy) / n;
        double varX = sxx - (sx * sx) / n;
        double varY = syy - (sy * sy) / n;
        if (varX <= 0) return new Regression(0, 0);
        double slope = cov / varX;
        double r2 = varY > 0 ? (cov * cov) / (varX * varY) : 0;
        return new Regression(slope, Math.max(0, Math.min(1, r2)));
    }
}
