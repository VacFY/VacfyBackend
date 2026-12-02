package com.dev.vacfy.monitoring.application.internal.outboundservices;

import com.dev.vacfy.monitoring.domain.model.aggregates.Alert;
import com.dev.vacfy.monitoring.interfaces.acl.AlertChangedEvent;
import com.dev.vacfy.monitoring.interfaces.acl.TelemetryAcceptedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Publica los eventos internos de monitoreo para otros módulos (VacTy Intelligence).
 * Nunca lanza excepciones: si un oyente falla, el registro de temperaturas y las alertas siguen igual.
 */
@Component
public class MonitoringEventPublisher {
    private static final Logger LOGGER = LoggerFactory.getLogger(MonitoringEventPublisher.class);
    private final ApplicationEventPublisher publisher;

    public MonitoringEventPublisher(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    public void telemetryAccepted(String contenedor, double temperatura, Double humedad, Instant receivedAt) {
        safely(new TelemetryAcceptedEvent(contenedor, temperatura, humedad, receivedAt));
    }

    public void alertChanged(Alert alert, String change) {
        if (alert == null || alert.getId() == null) return;
        safely(new AlertChangedEvent(alert.getId(), alert.getContenedor(), alert.getType().name(),
                alert.getSeverity().name(), alert.getStatus().name(), change, alert.getStartedAt(), alert.getResolvedAt()));
    }

    private void safely(Object event) {
        try {
            publisher.publishEvent(event);
        } catch (Exception e) {
            LOGGER.warn("Un oyente de {} falló; el monitoreo continúa", event.getClass().getSimpleName(), e);
        }
    }
}
