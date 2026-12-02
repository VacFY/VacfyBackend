package com.dev.vacfy.monitoring.interfaces.acl;

import java.time.Instant;

/**
 * Evento interno: una alerta se abrió, subió de severidad, se marcó como vista o se cerró.
 *
 * @param change OPENED, ESCALATED o UPDATED (vista o cerrada: ver {@code status})
 * @param type   nombre de AlertType (OUT_OF_RANGE, RISK_FORECAST, …)
 * @param status ACTIVE, ACKNOWLEDGED o RESOLVED
 */
public record AlertChangedEvent(Long alertId, String contenedor, String type, String severity, String status,
                                String change, Instant startedAt, Instant resolvedAt) {
    public static final String OPENED = "OPENED";
    public static final String ESCALATED = "ESCALATED";
    public static final String UPDATED = "UPDATED";

    public boolean isOpened() {
        return OPENED.equals(change);
    }

    public boolean isResolved() {
        return "RESOLVED".equals(status);
    }
}
