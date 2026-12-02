package com.dev.vacfy.intelligence.interfaces.rest;

import com.dev.vacfy.intelligence.application.internal.commandservices.IncidentService;
import com.dev.vacfy.intelligence.domain.model.views.IncidentViews.IncidentDossierView;
import com.dev.vacfy.intelligence.domain.model.views.IncidentViews.IncidentSummaryView;
import com.dev.vacfy.intelligence.domain.model.views.IncidentViews.QuestionTurnView;
import com.dev.vacfy.intelligence.interfaces.rest.resources.IntelligenceResources.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping(value = "/api/v1/intelligence/incidents", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Intelligence · Incidents", description = "Investigación de excursiones térmicas: hechos, preguntas, hipótesis y revisión")
public class IncidentsController {
    private final IncidentService incidentService;

    public IncidentsController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @GetMapping
    @Operation(summary = "Incidentes recientes", description = "Los 100 más recientes de los termos que puede ver. `contenedor` es opcional.")
    public ResponseEntity<List<IncidentSummaryView>> list(@RequestParam(required = false) String contenedor, HttpServletRequest request) {
        return ResponseEntity.ok(incidentService.list(RequestCaller.from(request), contenedor));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Abrir el incidente de una alerta",
            description = "Cada OUT_OF_RANGE abre su incidente automáticamente. Con este endpoint se abre el de otra alerta "
                    + "de temperatura o del sensor (RAPID_CHANGE, SENSOR_OFFLINE, INVALID_READING). Si ya existe, lo devuelve.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Expediente"),
            @ApiResponse(responseCode = "400", description = "La alerta no es de temperatura ni del sensor", content = @Content),
            @ApiResponse(responseCode = "404", description = "La alerta no existe", content = @Content)
    })
    public ResponseEntity<IncidentDossierView> create(@RequestBody CreateIncidentResource resource, HttpServletRequest request) {
        return ResponseEntity.ok(incidentService.create(RequestCaller.from(request), resource.alertId()));
    }

    @GetMapping("/question-bank")
    @Operation(summary = "Banco fijo de preguntas",
            description = "Las preguntas que se usan sin IA. La app puede guardarlas para ofrecer el formulario básico sin conexión "
                    + "y enviar las respuestas después (con clientId).")
    public ResponseEntity<List<Map<String, Object>>> questionBank() {
        return ResponseEntity.ok(incidentService.questionBank());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Expediente del incidente",
            description = "Hechos calculados, lotes potencialmente expuestos, evidencias (E1, E2…), preguntas, último análisis y estado "
                    + "de revisión. No autoriza utilizar ni descartar vacunas.")
    public ResponseEntity<IncidentDossierView> get(@PathVariable Long id, HttpServletRequest request) {
        return ResponseEntity.ok(incidentService.get(RequestCaller.from(request), id));
    }

    @PostMapping("/{id}/questions/next")
    @Operation(summary = "Siguientes preguntas",
            description = "Devuelve las pendientes o propone hasta 3 nuevas (IA dentro de una lista cerrada de datos; sin IA, el banco "
                    + "fijo). Nunca repite un dato ya preguntado. `finished=true` cuando se llegó al máximo o ya no hay más que preguntar.")
    public ResponseEntity<QuestionTurnView> next(@PathVariable Long id, HttpServletRequest request) {
        return ResponseEntity.ok(incidentService.nextQuestions(RequestCaller.from(request), id));
    }

    @PostMapping(value = "/{id}/answers", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Responder preguntas", description = "Cada respuesta se guarda como evidencia. Con clientId, reenviar no duplica.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Expediente actualizado"),
            @ApiResponse(responseCode = "400", description = "Respuesta inválida para el tipo de pregunta", content = @Content),
            @ApiResponse(responseCode = "409", description = "El expediente ya está en revisión", content = @Content)
    })
    public ResponseEntity<IncidentDossierView> answer(@PathVariable Long id, @RequestBody AnswersResource resource, HttpServletRequest request) {
        List<IncidentService.AnswerCommand> answers = resource.answers() == null ? List.of() : resource.answers().stream()
                .map(a -> new IncidentService.AnswerCommand(a.questionId(), a.answer(), a.clientId(), a.observedAt())).toList();
        return ResponseEntity.ok(incidentService.answer(RequestCaller.from(request), id, answers));
    }

    @PostMapping(value = "/{id}/evidence", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Registrar una acción o nota", description = "Acción realizada por el personal (ACCION) u observación (NOTA).")
    public ResponseEntity<IncidentDossierView> evidence(@PathVariable Long id, @RequestBody EvidenceResource resource, HttpServletRequest request) {
        return ResponseEntity.ok(incidentService.addEvidence(RequestCaller.from(request), id, resource.kind(), resource.description(),
                resource.clientId(), resource.observedAt()));
    }

    @PostMapping("/{id}/analysis")
    @Operation(summary = "Analizar el expediente",
            description = "Recalcula los hechos y pide a la IA hipótesis (siempre NO_CONFIRMADA y citando evidencias), contradicciones, "
                    + "información faltante y una cronología preliminar, con fuentes de protocolos aprobados. Sin IA: cronología y "
                    + "faltantes por plantilla, sin hipótesis.")
    public ResponseEntity<IncidentDossierView> analyze(@PathVariable Long id, HttpServletRequest request) {
        return ResponseEntity.ok(incidentService.analyze(RequestCaller.from(request), id));
    }

    @PostMapping("/{id}/submit")
    @Operation(summary = "Enviar a revisión", description = "Desde aquí el expediente ya no cambia.")
    public ResponseEntity<IncidentDossierView> submit(@PathVariable Long id, HttpServletRequest request) {
        return ResponseEntity.ok(incidentService.submit(RequestCaller.from(request), id));
    }

    @PostMapping(value = "/{id}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Marcar como revisado (supervisor)", description = "Solo SUPERVISOR, y solo expedientes EN_REVISION.")
    public ResponseEntity<IncidentDossierView> review(@PathVariable Long id, @RequestBody(required = false) ReviewResource resource,
                                                      HttpServletRequest request) {
        return ResponseEntity.ok(incidentService.review(RequestCaller.from(request), id, resource == null ? null : resource.notes()));
    }
}
