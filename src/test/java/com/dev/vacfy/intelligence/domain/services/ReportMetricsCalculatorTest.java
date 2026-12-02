package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.ReadingPoint;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ReportMetricsCalculatorTest {
    private static final Instant FROM = Instant.parse("2026-12-02T13:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-02T14:00:00Z");

    static ReportFacts sampleFacts() {
        List<ReadingPoint> readings = new ArrayList<>();
        for (int s = 0; s <= 3600; s += 30) readings.add(new ReadingPoint(s < 600 ? 9.0 : 5.0, FROM.plusSeconds(s)));
        List<AlertRow> alerts = List.of(
                new AlertRow("alerta:1", 1L, "OUT_OF_RANGE", "CRITICAL", "RESOLVED", "Temperatura alta", FROM, FROM.plusSeconds(600)),
                new AlertRow("alerta:2", 2L, "LOT_EXPIRING", "WARNING", "ACTIVE", "Lote AB1 vence pronto", FROM.minusSeconds(86400), null));
        List<IncidentRow> incidents = List.of(new IncidentRow("incidente:5", 5L, "CALOR", "EN_INVESTIGACION", FROM, FROM.plusSeconds(600), 2, false));
        List<LotRow> lots = List.of(
                new LotRow("lote:1", 1L, "Pentavalente", "AB1", "2027-12-31", "ACTIVE", FROM.minusSeconds(86400), null, null),
                new LotRow("lote:2", 2L, "SPR", "S1", "2027-03-31", "DISCARDED", FROM.plusSeconds(60), FROM.plusSeconds(1200), "Roto"));
        List<DoseRow> doses = List.of(new DoseRow(1L, "Pentavalente", 12), new DoseRow(2L, "SPR", 8));
        List<ActionRow> actions = List.of(new ActionRow("incidente:5", "Se cambiaron los paquetes fríos.", FROM.plusSeconds(700), "Expediente 5"));
        return ReportMetricsCalculator.compute(new ReportMetricsCalculator.Input("001", "Puesto Huambos", 3L, "Sin novedades.",
                FROM, TO, 2, 8, readings, alerts, incidents, lots, doses, actions, 90, ZoneId.of("America/Lima")));
    }

    @Test
    void metricsMatchTheRecords() {
        ReportFacts f = sampleFacts();
        Map<String, String> m = f.metrics();
        assertEquals("121", m.get("temp.lecturas"));
        assertEquals("9,0", m.get("temp.max"));
        assertEquals("5,0", m.get("temp.min"));
        assertEquals("10,0", m.get("temp.minutos_fuera"));
        assertEquals("83,3", m.get("temp.pct_en_rango"));
        assertEquals("0", m.get("temp.vacios"));
        assertEquals("2", m.get("alertas.total"));
        assertEquals("1", m.get("alertas.criticas"));
        assertEquals("1", m.get("alertas.abiertas"));
        assertEquals("1", m.get("incidentes.pendientes"));
        assertEquals("0", m.get("incidentes.revisados"));
        assertEquals("1", m.get("lotes.ingresados"));
        assertEquals("1", m.get("lotes.descartados"));
        assertEquals("20", m.get("dosis.total"));
        assertEquals("2", m.get("acciones.total")); // la acción del expediente + la observación de cierre
        assertEquals("02/12/2026 08:00", m.get("periodo.desde")); // hora de Lima
    }

    @Test
    void pendingItemsAndReferences() {
        ReportFacts f = sampleFacts();
        assertTrue(f.pending().stream().anyMatch(p -> p.contains("Incidente 5") && p.contains("pendiente de evaluación")));
        assertTrue(f.pending().stream().anyMatch(p -> p.contains("Alerta 2")));
        assertTrue(f.refs().containsAll(List.of("alerta:1", "alerta:2", "incidente:5", "lote:1", "lote:2", "jornada:3")));
    }

    @Test
    void periodWithoutReadingsIsNotInvented() {
        ReportFacts f = ReportMetricsCalculator.compute(new ReportMetricsCalculator.Input("001", null, null, null, FROM, TO, 2, 8,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), 90, ZoneId.of("UTC")));
        assertEquals("0", f.metrics().get("temp.lecturas"));
        assertEquals("—", f.metrics().get("temp.max"));
        assertEquals("—", f.metrics().get("dosis.total"));
        assertTrue(f.pending().isEmpty());
    }
}
