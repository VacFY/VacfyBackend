package com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiOutput;

import java.util.List;

/** Salida de report-narrative. Cada sección se valida aparte con NarrativeRules (marcadores, cifras, decisiones). */
public record ReportNarrativeOutput(List<Seccion> secciones) implements AiOutput {

    public record Seccion(String clave, String texto, List<String> referencias) { }

    @Override
    public void validate() {
        if (secciones == null || secciones.isEmpty()) throw new IllegalArgumentException("sin secciones");
        if (secciones.size() > 10) throw new IllegalArgumentException("demasiadas secciones");
    }
}
