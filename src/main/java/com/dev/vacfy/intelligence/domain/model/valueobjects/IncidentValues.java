package com.dev.vacfy.intelligence.domain.model.valueobjects;

/** Tipos de Incident Intelligence. */
public final class IncidentValues {
    private IncidentValues() { }

    /** ABIERTO → EN_INVESTIGACION → EN_REVISION → REVISADO (el expediente ya no cambia). */
    public enum IncidentStatus {
        ABIERTO, EN_INVESTIGACION, EN_REVISION, REVISADO;

        public boolean isLocked() {
            return this == EN_REVISION || this == REVISADO;
        }
    }

    /** Hacia dónde fue la excursión (lo calcula el código con la alerta y el rango). */
    public enum IncidentCause { CALOR, FRIO, SIN_DATOS, OTRO }

    /** SENSOR, ALERTA y LOTE los calcula el sistema; RESPUESTA, ACCION y NOTA los aporta el personal. */
    public enum EvidenceKind {
        SENSOR, ALERTA, LOTE, RESPUESTA, ACCION, NOTA;

        public boolean isComputed() {
            return this == SENSOR || this == ALERTA || this == LOTE;
        }
    }

    public enum QuestionStatus { PENDIENTE, RESPONDIDA }

    public enum AnswerType { SI_NO, OPCION, TEXTO }

    /** IA = la propuso el modelo; BANCO = banco fijo de preguntas (sin IA). */
    public enum QuestionOrigin { IA, BANCO }

    /** Por qué terminó la etapa de preguntas. */
    public enum ClosingReason { LIMITE_PREGUNTAS, SIN_MAS_PREGUNTAS, ENVIADO_A_REVISION }
}
