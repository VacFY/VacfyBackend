package com.dev.vacfy.intelligence.application.internal.outboundservices.ai;

/**
 * Salida estructurada de una tarea. validate() se ejecuta antes de persistir o mostrar la salida y lanza
 * IllegalArgumentException si no cumple las reglas (campos vacíos, tamaños, decisiones clínicas…).
 */
public interface AiOutput {
    void validate();
}
