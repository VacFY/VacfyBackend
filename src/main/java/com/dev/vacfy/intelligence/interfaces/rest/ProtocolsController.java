package com.dev.vacfy.intelligence.interfaces.rest;

import com.dev.vacfy.intelligence.application.internal.commandservices.ProtocolService;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProtocolView;
import com.dev.vacfy.intelligence.interfaces.rest.resources.IntelligenceResources.CreateProtocolResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping(value = "/api/v1/intelligence/protocols", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Intelligence · Protocols", description = "Protocolos y procedimientos versionados (fuentes de la IA)")
public class ProtocolsController {
    private final ProtocolService protocolService;

    public ProtocolsController(ProtocolService protocolService) {
        this.protocolService = protocolService;
    }

    @GetMapping
    @Operation(summary = "Catálogo", description = "Todas las versiones (sin el texto). Los procedimientos PRE-* son los que sugiere el pronóstico.")
    public ResponseEntity<List<ProtocolView>> list() {
        return ResponseEntity.ok(protocolService.list());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Una versión, con su texto")
    public ResponseEntity<ProtocolView> get(@PathVariable Long id) {
        return ResponseEntity.ok(protocolService.get(id));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Cargar una versión (supervisor)",
            description = "Crea la versión siguiente del código en BORRADOR. Solo las versiones APROBADO se usan como fuente en los "
                    + "expedientes. Para cambiar un procedimiento PRE-*, cargue una versión nueva con el mismo código y apruébela.")
    public ResponseEntity<ProtocolView> create(@RequestBody CreateProtocolResource resource, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(protocolService.create(RequestCaller.from(request), resource.code(),
                resource.kind(), resource.title(), resource.source(), resource.content()));
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Aprobar una versión (supervisor)", description = "La versión aprobada anterior del mismo código pasa a REEMPLAZADO.")
    public ResponseEntity<ProtocolView> approve(@PathVariable Long id, HttpServletRequest request) {
        return ResponseEntity.ok(protocolService.approve(RequestCaller.from(request), id));
    }
}
