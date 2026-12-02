package com.dev.vacfy.intelligence.application.internal.outboundservices.ai;

/**
 * Puerto único hacia la IA generativa. La implementación encapsula al proveedor, los prompts versionados,
 * el esquema JSON de salida, los reintentos, la cuota por usuario y la auditoría. Nunca lanza excepciones:
 * si algo falla devuelve un AiResult no exitoso y el módulo usa su plantilla de respaldo.
 */
public interface AiGateway {

    /**
     * @param request    tarea, hechos (solo datos operativos) y a quién se atribuye la llamada
     * @param outputType clase de la salida; si implementa AiOutput, se valida antes de devolverla
     */
    <T> AiResult<T> generate(AiRequest request, Class<T> outputType);

    /** La salida pasó el esquema pero el módulo la rechazó (p. ej. cita evidencias que no existen). */
    void markRejected(Long interactionId, String reason);

    AiStatus status();

    /**
     * Estado público de la IA (sin la clave).
     *
     * @param budgetUsd         tope mensual configurado (null = sin tope)
     * @param spentThisMonthUsd gasto estimado del mes con los tokens auditados (null si la IA está apagada)
     */
    record AiStatus(boolean enabled, String provider, String model, String reason, Double budgetUsd, Double spentThisMonthUsd) { }
}
