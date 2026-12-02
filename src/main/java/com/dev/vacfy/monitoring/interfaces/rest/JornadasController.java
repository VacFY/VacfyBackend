package com.dev.vacfy.monitoring.interfaces.rest;

import com.dev.vacfy.monitoring.domain.model.aggregates.Jornada;
import com.dev.vacfy.monitoring.domain.model.valueobjects.JornadaDose;
import com.dev.vacfy.monitoring.domain.services.JornadaService;
import com.dev.vacfy.monitoring.interfaces.rest.resources.ApiErrorResource;
import com.dev.vacfy.monitoring.interfaces.rest.resources.JornadaResources.CloseJornadaResource;
import com.dev.vacfy.monitoring.interfaces.rest.resources.JornadaResources.DoseResource;
import com.dev.vacfy.monitoring.interfaces.rest.resources.JornadaResources.JornadaResource;
import com.dev.vacfy.monitoring.interfaces.rest.resources.JornadaResources.OpenJornadaResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping(value = "/api/v1/jornadas", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Jornadas", description = "Jornadas de vacunación: un termo, un establecimiento y las dosis aplicadas")
public class JornadasController {
    private final JornadaService jornadaService;

    public JornadasController(JornadaService jornadaService) {
        this.jornadaService = jornadaService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Abrir una jornada",
            description = "Un termo solo puede tener una jornada abierta. La enfermera solo abre jornadas con sus termos.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Jornada abierta"),
            @ApiResponse(responseCode = "400", description = "Falta el termo o el establecimiento",
                    content = @Content(schema = @Schema(implementation = ApiErrorResource.class))),
            @ApiResponse(responseCode = "403", description = "El termo no está asignado a esta enfermera", content = @Content),
            @ApiResponse(responseCode = "409", description = "El termo ya tiene una jornada abierta", content = @Content)
    })
    public ResponseEntity<JornadaResource> open(@RequestBody OpenJornadaResource resource, HttpServletRequest request) {
        Jornada jornada = jornadaService.open(RequestViewer.from(request), resource.contenedor(), resource.establecimiento());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResource(jornada));
    }

    @PatchMapping(value = "/{id}/close", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Cerrar una jornada",
            description = "Registra las dosis aplicadas por vacuna (totales, sin datos de pacientes) y las observaciones. "
                    + "Solo quien la abrió o un supervisor puede cerrarla.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Jornada cerrada"),
            @ApiResponse(responseCode = "400", description = "Dosis inválidas o vacuna inexistente", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sin acceso al termo o no es quien la abrió", content = @Content),
            @ApiResponse(responseCode = "404", description = "La jornada no existe", content = @Content),
            @ApiResponse(responseCode = "409", description = "Ya estaba cerrada", content = @Content)
    })
    public ResponseEntity<JornadaResource> close(@PathVariable Long id, @RequestBody CloseJornadaResource resource,
                                                 HttpServletRequest request) {
        List<JornadaDose> doses = resource.doses() == null ? List.of()
                : resource.doses().stream().map(d -> new JornadaDose(d.vaccineId(), d.doses())).toList();
        Jornada jornada = jornadaService.close(RequestViewer.from(request), id, doses, resource.observaciones());
        return ResponseEntity.ok(toResource(jornada));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Ver una jornada")
    public ResponseEntity<JornadaResource> get(@PathVariable Long id, HttpServletRequest request) {
        return ResponseEntity.ok(toResource(jornadaService.get(RequestViewer.from(request), id)));
    }

    @GetMapping
    @Operation(summary = "Jornadas recientes", description = "Las 100 más recientes de los termos que puede ver. `contenedor` es opcional.")
    public ResponseEntity<List<JornadaResource>> list(@RequestParam(required = false) String contenedor, HttpServletRequest request) {
        return ResponseEntity.ok(jornadaService.list(RequestViewer.from(request), contenedor).stream()
                .map(JornadasController::toResource).toList());
    }

    static JornadaResource toResource(Jornada j) {
        return new JornadaResource(j.getId(), j.getContenedor(), j.getEstablecimiento(), j.getResponsableId(),
                j.getStatus().name(), j.getStartedAt().toString(), j.getEndedAt() == null ? null : j.getEndedAt().toString(),
                j.getObservaciones(),
                j.getDoses().stream().map(d -> new DoseResource(d.getVaccineId(), d.getDoses())).toList(),
                j.totalDoses());
    }
}
