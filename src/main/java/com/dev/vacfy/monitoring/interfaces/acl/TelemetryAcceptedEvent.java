package com.dev.vacfy.monitoring.interfaces.acl;

import java.time.Instant;

/**
 * Evento interno: llegó una lectura válida de un termo. Se publica con cada lectura (no solo las que se
 * guardan en la base de datos), así que quien lo escuche debe ser rápido y no lanzar excepciones.
 */
public record TelemetryAcceptedEvent(String contenedor, double temperatura, Double humedad, Instant receivedAt) { }
