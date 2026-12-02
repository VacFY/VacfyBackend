package com.dev.vacfy.monitoring.domain.model.valueobjects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Getter;

/** Dosis aplicadas de una vacuna durante una jornada (dato agregado: no identifica pacientes). */
@Embeddable
@Getter
public class JornadaDose {
    @Column(name = "vaccine_id", nullable = false)
    private Long vaccineId;

    @Column(nullable = false)
    private Integer doses;

    protected JornadaDose() { }

    public JornadaDose(Long vaccineId, Integer doses) {
        this.vaccineId = vaccineId;
        this.doses = doses;
    }
}
