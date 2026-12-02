package com.dev.vacfy.intelligence.application.internal.outboundservices.ai;

/**
 * Una solicitud al AI Gateway.
 *
 * @param facts       objeto que se serializa a JSON y se envía como datos (nunca como instrucciones). Solo datos
 *                    operativos: sin nombres, DNI ni datos de pacientes
 * @param userId      a quién se atribuye (cuota y auditoría); null = sistema
 * @param subjectType PREDICTION, INCIDENT o REPORT
 * @param subjectId   termo, id del incidente o del informe
 */
public record AiRequest(AiTask task, Object facts, String userId, String subjectType, String subjectId) { }
