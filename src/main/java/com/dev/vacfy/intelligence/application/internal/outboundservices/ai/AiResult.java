package com.dev.vacfy.intelligence.application.internal.outboundservices.ai;

/**
 * Resultado del AI Gateway. Si no es OK, value es null y message explica por qué (para mostrar al usuario).
 *
 * @param interactionId id del registro de auditoría (ai_interactions); null si no llegó a llamarse al proveedor
 */
public record AiResult<T>(Status status, T value, String model, String promptVersion, Long interactionId, String message) {

    public enum Status {
        OK,
        /** No hay proveedor o API key configurados. */
        DISABLED,
        /** El usuario superó su cuota de solicitudes por hora. */
        RATE_LIMITED,
        /** Se alcanzó el presupuesto mensual de IA (AI_MONTHLY_BUDGET_USD). */
        BUDGET_EXHAUSTED,
        /** El proveedor no respondió a tiempo, está saturado o no hay conexión. */
        UNAVAILABLE,
        /** El modelo declinó responder. */
        REFUSED,
        /** La respuesta no cumplió el esquema o las reglas de validación. */
        INVALID_OUTPUT,
        /** Error de configuración o del proveedor (p. ej. API key inválida). */
        ERROR
    }

    public boolean isOk() {
        return status == Status.OK && value != null;
    }

    public static <T> AiResult<T> failed(Status status, String promptVersion, Long interactionId, String message) {
        return new AiResult<>(status, null, null, promptVersion, interactionId, message);
    }
}
