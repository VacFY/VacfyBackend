package com.dev.vacfy.intelligence.interfaces.rest;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiGateway;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiTask;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping(value = "/api/v1/intelligence", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Intelligence", description = "Estado de la IA")
public class IntelligenceStatusController {
    private final AiGateway ai;

    public IntelligenceStatusController(AiGateway ai) {
        this.ai = ai;
    }

    @GetMapping("/status")
    @Operation(summary = "Estado de la IA",
            description = "Si la IA está activa, con qué modelo, el presupuesto mensual y lo gastado (estimado con los tokens auditados), "
                    + "y las versiones de prompt. Nunca devuelve la API key. "
                    + "Con la IA desactivada, todo funciona con plantillas (aiEnabled=false).")
    public ResponseEntity<Map<String, Object>> status() {
        AiGateway.AiStatus status = ai.status();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("aiEnabled", status.enabled());
        body.put("provider", status.provider());
        body.put("model", status.model());
        body.put("reason", status.reason());
        body.put("monthlyBudgetUsd", status.budgetUsd());
        body.put("spentThisMonthUsd", status.spentThisMonthUsd());
        body.put("prompts", Arrays.stream(AiTask.values()).map(AiTask::promptVersion).toList());
        return ResponseEntity.ok(body);
    }
}
