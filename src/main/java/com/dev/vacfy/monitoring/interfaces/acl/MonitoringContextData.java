package com.dev.vacfy.monitoring.interfaces.acl;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Datos que el módulo de monitoreo entrega a otros módulos, sin exponer sus entidades. */
public final class MonitoringContextData {
    private MonitoringContextData() { }

    /** Qué termos ve el usuario: todos (supervisor) o los asignados, cada uno desde su fecha de asignación. */
    public record ContainerAccessData(boolean all, Map<String, Instant> assignedSince) {
        public boolean canSee(String contenedor) {
            return all || (contenedor != null && assignedSince.containsKey(contenedor));
        }

        public Set<String> containers() {
            return assignedSince.keySet();
        }
    }

    /** Rango del termo, calculado con sus lotes activos o su perfil. */
    public record ContainerRangeData(String profileName, double minTemp, double maxTemp,
                                     boolean freezeSensitive, boolean heatSensitive) { }

    public record ReadingData(double temperatura, Double humedad, Instant at) { }

    /** Lote con sus fechas de ingreso y retiro del termo (closedAt null = sigue en el termo). */
    public record LotData(Long lotId, String vaccine, String lotNumber, String expiryDate, String status,
                          Instant registeredAt, Instant closedAt, String closeReason,
                          Double minTemp, Double maxTemp, boolean freezeSensitive, boolean heatSensitive) { }

    public record AlertData(Long id, String contenedor, String type, String severity, String status, String title,
                            String message, Double triggerValue, Double minValue, Double maxValue,
                            Instant startedAt, Instant resolvedAt, String resolutionMessage) { }

    public record DoseData(Long vaccineId, String vaccine, int doses) { }

    public record JornadaData(Long id, String contenedor, String establecimiento, String responsableId, String status,
                              Instant startedAt, Instant endedAt, String observaciones, List<DoseData> doses) { }
}
