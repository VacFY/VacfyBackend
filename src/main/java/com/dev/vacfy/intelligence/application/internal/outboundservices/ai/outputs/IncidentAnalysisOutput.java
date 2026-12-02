package com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiOutput;

import java.util.List;

/** Salida de incident-analysis. Las referencias a evidencias y fuentes las valida AnalysisRules. */
public record IncidentAnalysisOutput(List<Hipotesis> hipotesis, List<Contradiccion> contradicciones, List<String> desconocidos,
                                     List<Hecho> cronologia, List<String> fuentes) implements AiOutput {

    public record Hipotesis(String enunciado, List<String> evidencias, List<String> contradicen, String confianza) { }

    public record Contradiccion(String descripcion, List<String> evidencias) { }

    public record Hecho(String hecho, List<String> evidencias) { }

    @Override
    public void validate() {
        if (hipotesis == null || contradicciones == null || desconocidos == null || cronologia == null || fuentes == null) {
            throw new IllegalArgumentException("faltan campos del análisis");
        }
        if (hipotesis.size() > 10 || cronologia.size() > 40) throw new IllegalArgumentException("análisis demasiado largo");
    }
}
