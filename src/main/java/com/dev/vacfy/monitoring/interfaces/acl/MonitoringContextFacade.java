package com.dev.vacfy.monitoring.interfaces.acl;

import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Lo que el módulo de monitoreo ofrece a VacTy Intelligence: lecturas, rango, lotes con sus fechas, alertas,
 * jornadas, control de acceso y el aviso preventivo RISK_FORECAST. Los cálculos de rango y acceso siguen
 * siendo de monitoreo; Intelligence no los repite.
 */
public interface MonitoringContextFacade {
    boolean containerExists(String contenedor);

    ContainerAccessData access(String userId, boolean supervisor);

    ContainerRangeData range(String contenedor);

    /** Lecturas guardadas en orden cronológico (máximo 5000). */
    List<ReadingData> readings(String contenedor, Instant from, Instant to);

    /** Lotes que estuvieron en el termo en algún momento entre from y to. */
    List<LotData> lotsPresent(String contenedor, Instant from, Instant to);

    Optional<AlertData> alert(Long alertId);

    /** Alertas del termo abiertas en algún momento entre from y to, de la más antigua a la más reciente. */
    List<AlertData> alerts(String contenedor, Instant from, Instant to);

    Optional<JornadaData> jornada(Long jornadaId);

    /** Abre el aviso RISK_FORECAST si no hay uno abierto. Devuelve true si lo abrió. */
    boolean openForecastAdvisory(String contenedor, String title, String message, Double temperature);

    /** Cierra el aviso RISK_FORECAST abierto, si lo hay. Devuelve true si cerró uno. */
    boolean resolveForecastAdvisory(String contenedor, String message);

    boolean hasOpenForecastAdvisory(String contenedor);
}
