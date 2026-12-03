package com.dev.vacfy.intelligence.domain.model.aggregates;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/**
 * Historial del pronóstico para evaluarlo después (anticipación, falsas alarmas, sensibilidad): se guarda cada
 * cambio de nivel, cada aviso preventivo abierto o cerrado y cada excursión real (OUT_OF_RANGE).
 */
@Entity
@Table(name = "forecast_events", indexes = @Index(name = "idx_forecast_events_contenedor_at", columnList = "contenedor, occurred_at"))
@Getter
public class ForecastEvent {
    public enum Kind { NIVEL, AVISO_ABIERTO, AVISO_CERRADO, EXCURSION }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String contenedor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Kind kind;

    /** BAJO, MEDIO, ALTO o SIN_DATOS (cuando el riesgo no puede estimarse). */
    @Column(length = 16)
    private String level;

    @Column(name = "previous_level", length = 16)
    private String previousLevel;

    @Column(length = 16)
    private String pattern;

    @Column(name = "minutes_to_limit")
    private Double minutesToLimit;

    private Double confidence;

    private Double temperature;

    @Column(name = "alert_id")
    private Long alertId;

    @Column(name = "occurred_at", nullable = false)
    private Instant at;

    protected ForecastEvent() { }

    public ForecastEvent(String contenedor, Kind kind, String level, String previousLevel, String pattern,
                         Double minutesToLimit, Double confidence, Double temperature, Long alertId, Instant at) {
        this.contenedor = contenedor;
        this.kind = kind;
        this.level = level;
        this.previousLevel = previousLevel;
        this.pattern = pattern;
        this.minutesToLimit = minutesToLimit;
        this.confidence = confidence;
        this.temperature = temperature;
        this.alertId = alertId;
        this.at = at;
    }
}
