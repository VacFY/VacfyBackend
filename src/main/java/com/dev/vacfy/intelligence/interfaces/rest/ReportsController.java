package com.dev.vacfy.intelligence.interfaces.rest;

import com.dev.vacfy.intelligence.application.internal.commandservices.ReportService;
import com.dev.vacfy.intelligence.domain.model.views.ReportViews.ReportSummaryView;
import com.dev.vacfy.intelligence.domain.model.views.ReportViews.ReportView;
import com.dev.vacfy.intelligence.domain.model.views.ReportViews.VersionSummaryView;
import com.dev.vacfy.intelligence.interfaces.rest.resources.IntelligenceResources.CreateReportResource;
import com.dev.vacfy.intelligence.interfaces.rest.resources.IntelligenceResources.UpdateReportResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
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
@RequestMapping(value = "/api/v1/intelligence/reports", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Intelligence · Reports", description = "Informes técnicos de jornada o periodo, con versiones y aprobación")
public class ReportsController {
    private final ReportService reportService;

    public ReportsController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    @Operation(summary = "Informes recientes", description = "Los 100 más recientes de los termos que puede ver. `contenedor` es opcional.")
    public ResponseEntity<List<ReportSummaryView>> list(@RequestParam(required = false) String contenedor, HttpServletRequest request) {
        return ResponseEntity.ok(reportService.list(RequestCaller.from(request), contenedor));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Generar un informe",
            description = """
                    De una jornada (`jornadaId`) o de un termo en un periodo de hasta 7 días (`contenedor`, `from`, `to`).

                    Las cifras las calcula el backend (`metrics`). La IA redacta las secciones con marcadores `{{clave}}` que \
                    el backend reemplaza (`renderedText`); una sección con cifras escritas a mano, marcadores desconocidos o \
                    decisiones sobre vacunas se descarta y se usa la plantilla. Sin IA, todo sale de la plantilla \
                    (`version.generatedBy=PLANTILLA`). Los incidentes no revisados aparecen como pendientes de evaluación.""")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Informe (versión 1)"),
            @ApiResponse(responseCode = "400", description = "Periodo inválido o mayor a 7 días", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sin acceso al termo", content = @Content),
            @ApiResponse(responseCode = "404", description = "La jornada o el termo no existen", content = @Content)
    })
    public ResponseEntity<ReportView> create(@RequestBody CreateReportResource resource, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reportService.create(RequestCaller.from(request), resource.jornadaId(),
                resource.contenedor(), resource.from(), resource.to()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Ver un informe", description = "La versión actual, o la indicada en `version`.")
    public ResponseEntity<ReportView> get(@PathVariable Long id, @RequestParam(required = false) Integer version, HttpServletRequest request) {
        return ResponseEntity.ok(reportService.get(RequestCaller.from(request), id, version));
    }

    @GetMapping("/{id}/versions")
    @Operation(summary = "Versiones y autoría")
    public ResponseEntity<List<VersionSummaryView>> versions(@PathVariable Long id, HttpServletRequest request) {
        return ResponseEntity.ok(reportService.versions(RequestCaller.from(request), id));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Corregir secciones",
            description = "Crea una versión nueva firmada por quien corrige (`generatedBy=USUARIO`). Si estaba aprobado, vuelve a BORRADOR. "
                    + "Los marcadores {{clave}} deben existir en `metrics`.")
    public ResponseEntity<ReportView> update(@PathVariable Long id, @RequestBody UpdateReportResource resource, HttpServletRequest request) {
        List<ReportService.SectionEdit> edits = resource.sections() == null ? List.of() : resource.sections().stream()
                .map(s -> new ReportService.SectionEdit(s.key(), s.text())).toList();
        return ResponseEntity.ok(reportService.update(RequestCaller.from(request), id, edits, resource.note()));
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Aprobar (supervisor)", description = "Aprueba la versión actual.")
    public ResponseEntity<ReportView> approve(@PathVariable Long id, HttpServletRequest request) {
        return ResponseEntity.ok(reportService.approve(RequestCaller.from(request), id));
    }

    @GetMapping(value = "/{id}/html", produces = MediaType.TEXT_HTML_VALUE)
    @Operation(summary = "Vista para imprimir",
            description = "HTML del informe (para imprimir o guardar como PDF desde el navegador). `version` es opcional.")
    public ResponseEntity<String> html(@PathVariable Long id, @RequestParam(required = false) Integer version, HttpServletRequest request) {
        ReportView view = reportService.get(RequestCaller.from(request), id, version);
        return ResponseEntity.ok().contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                .body(ReportHtmlRenderer.render(view, reportService.zone()));
    }
}
