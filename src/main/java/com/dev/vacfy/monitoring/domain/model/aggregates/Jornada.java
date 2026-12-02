package com.dev.vacfy.monitoring.domain.model.aggregates;

import com.dev.vacfy.monitoring.domain.model.valueobjects.JornadaDose;
import com.dev.vacfy.monitoring.domain.model.valueobjects.JornadaStatus;
import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Jornada de vacunación: un termo, un establecimiento y una responsable, desde que se abre hasta que se cierra.
 * Al cerrar se registran las dosis aplicadas por vacuna (totales, sin datos de pacientes).
 * Reporting Intelligence la usa para el informe de la jornada.
 */
@Entity
@Table(name = "jornadas", indexes = {
        @Index(name = "idx_jornadas_contenedor_status", columnList = "contenedor, status"),
        @Index(name = "idx_jornadas_started_at", columnList = "started_at")
})
@Getter
public class Jornada {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String contenedor;

    @Column(nullable = false, length = 150)
    private String establecimiento;

    /** Id (UUID) de quien abrió la jornada. */
    @Column(name = "responsable_id", nullable = false, length = 64)
    private String responsableId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private JornadaStatus status;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(length = 1000)
    private String observaciones;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "jornada_doses", joinColumns = @JoinColumn(name = "jornada_id"))
    private List<JornadaDose> doses = new ArrayList<>();

    protected Jornada() { }

    public Jornada(String contenedor, String establecimiento, String responsableId, Instant startedAt) {
        this.contenedor = contenedor;
        this.establecimiento = establecimiento;
        this.responsableId = responsableId;
        this.startedAt = startedAt;
        this.status = JornadaStatus.ABIERTA;
    }

    public boolean isOpen() {
        return status == JornadaStatus.ABIERTA;
    }

    public void close(List<JornadaDose> doses, String observaciones, Instant at) {
        this.doses.clear();
        if (doses != null) this.doses.addAll(doses);
        this.observaciones = observaciones;
        this.endedAt = at;
        this.status = JornadaStatus.CERRADA;
    }

    public int totalDoses() {
        return doses.stream().mapToInt(JornadaDose::getDoses).sum();
    }
}
