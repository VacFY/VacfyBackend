package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.ContainerAccessData;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import org.springframework.stereotype.Component;

/** Control de acceso de Intelligence: mismo criterio que alertas y lecturas (la enfermera, solo sus termos). */
@Component
public class AccessGuard {
    private final MonitoringContextFacade monitoring;

    public AccessGuard(MonitoringContextFacade monitoring) {
        this.monitoring = monitoring;
    }

    public ContainerAccessData access(Caller caller) {
        return monitoring.access(caller.userId(), caller.supervisor());
    }

    public void requireContainer(Caller caller, String contenedor) {
        if (contenedor == null || contenedor.isBlank()) throw IntelligenceException.invalid("Indique el termo (contenedor).");
        if (!access(caller).canSee(contenedor.trim())) {
            throw IntelligenceException.forbidden("No tiene acceso al termo " + contenedor + ": vincúlelo primero con su clave.");
        }
    }
}
