package com.dev.vacfy.monitoring.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** Cuerpos y respuestas de /api/v1/jornadas. */
public final class JornadaResources {
    private JornadaResources() { }

    @Schema(description = "Abrir una jornada de vacunación con un termo")
    public record OpenJornadaResource(
            @Schema(description = "Código del termo", example = "001") String contenedor,
            @Schema(description = "Establecimiento de salud", example = "Puesto de Salud Huambos") String establecimiento) { }

    @Schema(description = "Dosis aplicadas de una vacuna (total de la jornada)")
    public record DoseResource(
            @Schema(description = "Id de la vacuna (GET /api/v1/vaccines)", example = "3") Long vaccineId,
            @Schema(description = "Dosis aplicadas", example = "24") Integer doses) { }

    @Schema(description = "Cerrar la jornada: dosis aplicadas por vacuna y observaciones")
    public record CloseJornadaResource(List<DoseResource> doses,
                                       @Schema(description = "Opcional, hasta 1000 caracteres") String observaciones) { }

    @Schema(description = "Jornada de vacunación")
    public record JornadaResource(Long id, String contenedor, String establecimiento, String responsableId,
                                  @Schema(allowableValues = {"ABIERTA", "CERRADA"}) String status,
                                  String startedAt, String endedAt, String observaciones,
                                  List<DoseResource> doses, int totalDoses) { }
}
