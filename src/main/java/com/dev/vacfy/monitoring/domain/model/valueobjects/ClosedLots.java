package com.dev.vacfy.monitoring.domain.model.valueobjects;

import java.time.Instant;

/**
 * Lotes que ya salieron del termo (USED o DISCARDED). Sin lotes activos y con alguno cerrado, el termo terminó su
 * recorrido: la web lo muestra como cerrado en lugar de "sin señal", y si hubo descartes, cuenta por qué.
 *
 * @param lastClosedAt      cuándo se cerró el último lote
 * @param lastDiscardReason motivo del descarte más reciente (null si ninguno se descartó o no se escribió motivo)
 */
public record ClosedLots(int used, int discarded, Instant lastClosedAt, String lastDiscardReason) { }
