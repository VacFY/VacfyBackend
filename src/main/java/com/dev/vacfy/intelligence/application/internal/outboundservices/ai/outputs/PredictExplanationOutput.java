package com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiOutput;
import com.dev.vacfy.intelligence.domain.services.ClinicalDecisionGuard;

import java.util.List;

/** Salida de predict-explain (ver resources/intelligence/prompts/predict-explain.v1.schema.json). */
public record PredictExplanationOutput(String resumen, List<String> pasos, Boolean requiereSupervisor) implements AiOutput {
    @Override
    public void validate() {
        if (resumen == null || resumen.isBlank() || resumen.length() > 900) throw new IllegalArgumentException("resumen vacío o muy largo");
        if (pasos == null || pasos.isEmpty() || pasos.size() > 6) throw new IllegalArgumentException("se esperan de 1 a 6 pasos");
        for (String paso : pasos) {
            if (paso == null || paso.isBlank() || paso.length() > 300) throw new IllegalArgumentException("paso vacío o muy largo");
            ClinicalDecisionGuard.require(paso, "un paso");
        }
        if (requiereSupervisor == null) throw new IllegalArgumentException("falta requiereSupervisor");
        ClinicalDecisionGuard.require(resumen, "el resumen");
    }
}
