package com.dev.vacfy.monitoring.application.internal.commandservices;

import com.dev.vacfy.monitoring.application.internal.outboundservices.AlertPublisher;
import com.dev.vacfy.monitoring.application.internal.outboundservices.MonitoringEventPublisher;
import com.dev.vacfy.monitoring.application.internal.outboundservices.NotificationSender;
import com.dev.vacfy.monitoring.application.internal.outboundservices.PushNotification;
import com.dev.vacfy.monitoring.domain.model.aggregates.Alert;
import com.dev.vacfy.monitoring.domain.services.AlertTexts;
import com.dev.vacfy.monitoring.interfaces.acl.AlertChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Avisa a los clientes de cada cambio de una alerta: siempre por /ws/alerts y, cuando se abre o sube
 * a CRITICAL, también por notificación push. Además publica un AlertChangedEvent interno para VacTy Intelligence.
 */
@Component
public class AlertBroadcaster {
    private static final Logger LOGGER = LoggerFactory.getLogger(AlertBroadcaster.class);
    private final AlertPublisher alertPublisher;
    private final NotificationSender notificationSender;
    private final MonitoringEventPublisher eventPublisher;

    public AlertBroadcaster(AlertPublisher alertPublisher, NotificationSender notificationSender,
                            MonitoringEventPublisher eventPublisher) {
        this.alertPublisher = alertPublisher;
        this.notificationSender = notificationSender;
        this.eventPublisher = eventPublisher;
    }

    /** Alerta nueva: WebSocket + push. */
    public void opened(Alert alert) {
        alertPublisher.publish(alert);
        push(alert);
        eventPublisher.alertChanged(alert, AlertChangedEvent.OPENED);
    }

    /** Alerta que subió de severidad: WebSocket + push. */
    public void escalated(Alert alert) {
        alertPublisher.publish(alert);
        push(alert);
        eventPublisher.alertChanged(alert, AlertChangedEvent.ESCALATED);
    }

    /** Vista o cerrada: solo WebSocket. */
    public void updated(Alert alert) {
        alertPublisher.publish(alert);
        eventPublisher.alertChanged(alert, AlertChangedEvent.UPDATED);
    }

    private void push(Alert alert) {
        try {
            String title = alert.getTitle() != null ? alert.getTitle() : AlertTexts.fallbackTitle(alert.getType(), alert.getContenedor());
            notificationSender.send(new PushNotification(alert.getId(), alert.getContenedor(), alert.getType().name(),
                    alert.getSeverity().name(), title, alert.getMessage()));
        } catch (Exception e) {
            LOGGER.warn("No se pudo enviar la notificación de la alerta {}", alert.getId(), e);
        }
    }
}
