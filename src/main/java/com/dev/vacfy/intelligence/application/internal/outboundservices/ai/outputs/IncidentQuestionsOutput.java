package com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiOutput;

import java.util.List;

/** Salida de incident-questions. El filtro fino (datos repetidos o no permitidos) lo hace QuestionPlanner. */
public record IncidentQuestionsOutput(List<Pregunta> preguntas, Boolean informacionSuficiente) implements AiOutput {

    public record Pregunta(String factKey, String texto, String tipoRespuesta, List<String> opciones, String motivo) { }

    @Override
    public void validate() {
        if (preguntas == null) throw new IllegalArgumentException("falta preguntas");
        if (preguntas.size() > 5) throw new IllegalArgumentException("demasiadas preguntas");
        if (informacionSuficiente == null) throw new IllegalArgumentException("falta informacionSuficiente");
    }
}
