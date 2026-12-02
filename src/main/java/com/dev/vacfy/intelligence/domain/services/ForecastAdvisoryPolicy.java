package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.Forecast;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.RiskLevel;

/**
 * Decide cuándo abrir o cerrar el aviso preventivo RISK_FORECAST, con histéresis para no generar falsas alarmas
 * por una sola lectura: se abre tras N pronósticos ALTO seguidos (sin estar aún fuera de rango) y se cierra tras
 * N pronósticos BAJO o sin datos. Fuera de rango no hace nada: de eso se encarga la alerta OUT_OF_RANGE, y al
 * abrirse esa alerta el servicio cierra el aviso.
 */
public class ForecastAdvisoryPolicy {
    public enum Action { NONE, OPEN, RESOLVE }

    /** Estado por termo. advisoryOpen null = no se sabe (tras un reinicio): se consulta la base de datos. */
    public static final class State {
        int highStreak;
        int lowStreak;
        Boolean advisoryOpen;

        public Boolean getAdvisoryOpen() {
            return advisoryOpen;
        }

        public void setAdvisoryOpen(Boolean advisoryOpen) {
            this.advisoryOpen = advisoryOpen;
        }
    }

    private final int openAfter;
    private final int closeAfter;

    public ForecastAdvisoryPolicy(int openAfter, int closeAfter) {
        this.openAfter = Math.max(1, openAfter);
        this.closeAfter = Math.max(1, closeAfter);
    }

    /** Actualiza las rachas y dice qué hacer. Quien llama confirma el resultado con setAdvisoryOpen. */
    public Action next(State state, Forecast forecast) {
        if (forecast.outOfRange()) {
            state.lowStreak = 0;
            return Action.NONE;
        }
        if (forecast.estimable() && forecast.level() == RiskLevel.ALTO) {
            state.highStreak++;
            state.lowStreak = 0;
            if (state.highStreak >= openAfter && !Boolean.TRUE.equals(state.advisoryOpen)) return Action.OPEN;
            return Action.NONE;
        }
        if (!forecast.estimable() || forecast.level() == RiskLevel.BAJO) {
            state.lowStreak++;
            state.highStreak = 0;
            if (state.lowStreak >= closeAfter && !Boolean.FALSE.equals(state.advisoryOpen)) return Action.RESOLVE;
            return Action.NONE;
        }
        // MEDIO: mantiene el estado actual
        state.highStreak = 0;
        state.lowStreak = 0;
        return Action.NONE;
    }
}
