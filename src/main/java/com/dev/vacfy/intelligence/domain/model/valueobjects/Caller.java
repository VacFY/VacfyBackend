package com.dev.vacfy.intelligence.domain.model.valueobjects;

import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;

/** Quién hace la petición: su id y si es SUPERVISOR. */
public record Caller(String userId, boolean supervisor) {
    public static final String SYSTEM = "SISTEMA";

    public void requireSupervisor(String action) {
        if (!supervisor) throw IntelligenceException.forbidden("Solo un supervisor puede " + action + ".");
    }
}
