package com.dev.vacfy.intelligence.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** Cuerpos de las peticiones de /api/v1/intelligence. */
public final class IntelligenceResources {
    private IntelligenceResources() { }

    public record ErrorResource(String timestamp, int status, String error, String message, String path) { }

    @Schema(description = "Abrir (o recuperar) el incidente de una alerta de temperatura o del sensor")
    public record CreateIncidentResource(@Schema(example = "42") Long alertId) { }

    @Schema(description = "Respuesta a una pregunta del incidente")
    public record AnswerResource(
            @Schema(example = "7") Long questionId,
            @Schema(description = "SI_NO: Sí | No | No sé. OPCION: una de las opciones. TEXTO: hasta 500 caracteres", example = "Sí")
            String answer,
            @Schema(description = "Id generado en el celular (opcional): reenviar la misma respuesta no la duplica", example = "c0f9e7a2-1b")
            String clientId,
            @Schema(description = "Cuándo pasó (ISO-8601 UTC, opcional)", example = "2026-12-02T14:05:00Z") String observedAt) { }

    public record AnswersResource(List<AnswerResource> answers) { }

    @Schema(description = "Acción realizada o nota del personal")
    public record EvidenceResource(
            @Schema(allowableValues = {"ACCION", "NOTA"}, example = "ACCION") String kind,
            @Schema(example = "Cambié los paquetes fríos y moví el termo a la sombra.") String description,
            String clientId,
            @Schema(example = "2026-12-02T14:10:00Z") String observedAt) { }

    public record ReviewResource(@Schema(description = "Observaciones del supervisor (hasta 1000 caracteres)") String notes) { }

    @Schema(description = "Nueva versión de un protocolo o procedimiento (queda en BORRADOR hasta que un supervisor la apruebe)")
    public record CreateProtocolResource(
            @Schema(example = "NTS-CADENA-FRIO") String code,
            @Schema(allowableValues = {"PROTOCOLO", "PROCEDIMIENTO"}, example = "PROTOCOLO") String kind,
            @Schema(example = "Norma técnica de cadena de frío") String title,
            @Schema(description = "Referencia de la fuente oficial", example = "MINSA, versión vigente") String source,
            @Schema(description = "Texto (markdown o texto plano). Los títulos # dividen las secciones citables") String content) { }

    @Schema(description = "Informe de una jornada (jornadaId) o de un termo en un periodo (contenedor + from + to)")
    public record CreateReportResource(
            @Schema(example = "3") Long jornadaId,
            @Schema(example = "001") String contenedor,
            @Schema(description = "ISO-8601 UTC. Por defecto, 24 h antes de to", example = "2026-12-01T13:00:00Z") String from,
            @Schema(description = "ISO-8601 UTC. Por defecto, ahora", example = "2026-12-02T13:00:00Z") String to) { }

    public record SectionEditResource(
            @Schema(allowableValues = {"RESUMEN_OPERATIVO", "CONDICIONES_TERMICAS", "INCIDENTES", "ACCIONES", "PENDIENTES"}) String key,
            @Schema(description = "Texto corregido; puede usar marcadores {{clave}} de metrics") String text) { }

    public record UpdateReportResource(List<SectionEditResource> sections, @Schema(description = "Motivo de la corrección") String note) { }
}
