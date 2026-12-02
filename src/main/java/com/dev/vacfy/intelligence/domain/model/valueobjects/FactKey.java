package com.dev.vacfy.intelligence.domain.model.valueobjects;

import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.AnswerType;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.IncidentCause;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Lista cerrada de datos que se pueden preguntar al personal. La IA solo puede proponer preguntas sobre estos datos
 * (el esquema JSON lo impone) y cada dato se pregunta una sola vez. Sin IA, estas mismas preguntas forman el
 * banco fijo (el "formulario básico").
 */
public enum FactKey {
    TERMO_ABIERTO("termo_abierto", "¿Se abrió el termo durante este periodo?", AnswerType.SI_NO, List.of(),
            EnumSet.of(IncidentCause.CALOR, IncidentCause.FRIO, IncidentCause.OTRO)),
    APERTURAS("aperturas", "¿Cuántas veces se abrió el termo, aproximadamente?", AnswerType.OPCION,
            List.of("Ninguna", "1 a 3", "4 a 10", "Más de 10", "No sé"),
            EnumSet.of(IncidentCause.CALOR, IncidentCause.FRIO, IncidentCause.OTRO)),
    TAPA_CERRADA("tapa_cerrada", "¿La tapa del termo quedó bien cerrada?", AnswerType.SI_NO, List.of(),
            EnumSet.of(IncidentCause.CALOR, IncidentCause.FRIO)),
    EXPOSICION_SOLAR("exposicion_solar", "¿El termo estuvo al sol o cerca de una fuente de calor?", AnswerType.SI_NO, List.of(),
            EnumSet.of(IncidentCause.CALOR, IncidentCause.OTRO)),
    CAMBIO_PAQUETES("cambio_paquetes_frios", "¿Se cambiaron los paquetes fríos durante el periodo?", AnswerType.SI_NO, List.of(),
            EnumSet.of(IncidentCause.CALOR, IncidentCause.FRIO)),
    PAQUETES_ACONDICIONADOS("paquetes_acondicionados", "¿Los paquetes fríos se acondicionaron (sin escarcha) antes de colocarlos?",
            AnswerType.OPCION, List.of("Sí", "No", "No sé"), EnumSet.of(IncidentCause.FRIO)),
    CONTACTO_PAQUETES("contacto_paquetes", "¿Alguna vacuna estuvo en contacto directo con los paquetes fríos?", AnswerType.SI_NO,
            List.of(), EnumSet.of(IncidentCause.FRIO)),
    EN_TRASLADO("en_traslado", "¿El termo estaba en traslado durante el periodo?", AnswerType.SI_NO, List.of(),
            EnumSet.allOf(IncidentCause.class)),
    UBICACION("ubicacion_termo", "¿Dónde estaba el termo durante el periodo?", AnswerType.TEXTO, List.of(),
            EnumSet.of(IncidentCause.CALOR, IncidentCause.FRIO, IncidentCause.OTRO)),
    SENSOR_MOVIDO("sensor_movido", "¿Se movió o retiró el sensor de su lugar dentro del termo?", AnswerType.SI_NO, List.of(),
            EnumSet.allOf(IncidentCause.class)),
    SENSOR_ENERGIA("sensor_energia", "¿El sensor se quedó sin batería, sin señal o se apagó?", AnswerType.OPCION,
            List.of("Sí", "No", "No sé"), EnumSet.of(IncidentCause.SIN_DATOS, IncidentCause.OTRO)),
    ACCIONES_TOMADAS("acciones_tomadas", "¿Qué acciones se tomaron al notar el problema?", AnswerType.TEXTO, List.of(),
            EnumSet.allOf(IncidentCause.class)),
    OTRO("otro", "¿Hay algo más que haya pasado con el termo en este periodo?", AnswerType.TEXTO, List.of(),
            EnumSet.allOf(IncidentCause.class));

    private final String key;
    private final String question;
    private final AnswerType answerType;
    private final List<String> options;
    private final Set<IncidentCause> causes;

    FactKey(String key, String question, AnswerType answerType, List<String> options, Set<IncidentCause> causes) {
        this.key = key;
        this.question = question;
        this.answerType = answerType;
        this.options = options;
        this.causes = causes;
    }

    public String key() {
        return key;
    }

    public String question() {
        return question;
    }

    public AnswerType answerType() {
        return answerType;
    }

    public List<String> options() {
        return options;
    }

    public boolean appliesTo(IncidentCause cause) {
        return causes.contains(cause);
    }

    public static Optional<FactKey> fromKey(String key) {
        if (key == null) return Optional.empty();
        for (FactKey f : values()) if (f.key.equals(key.trim())) return Optional.of(f);
        return Optional.empty();
    }
}
