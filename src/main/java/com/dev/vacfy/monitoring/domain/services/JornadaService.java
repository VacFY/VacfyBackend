package com.dev.vacfy.monitoring.domain.services;

import com.dev.vacfy.monitoring.domain.model.aggregates.Jornada;
import com.dev.vacfy.monitoring.domain.model.valueobjects.JornadaDose;
import com.dev.vacfy.monitoring.domain.model.valueobjects.Viewer;

import java.util.List;

/** Abrir, cerrar y consultar jornadas de vacunación. La enfermera solo opera sobre sus termos. */
public interface JornadaService {
    Jornada open(Viewer viewer, String contenedor, String establecimiento);

    Jornada close(Viewer viewer, Long jornadaId, List<JornadaDose> doses, String observaciones);

    Jornada get(Viewer viewer, Long jornadaId);

    /** Las 100 más recientes; contenedor opcional. */
    List<Jornada> list(Viewer viewer, String contenedor);
}
