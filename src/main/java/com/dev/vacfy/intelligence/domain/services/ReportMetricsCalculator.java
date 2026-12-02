package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.ReadingPoint;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.*;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;

/**
 * Calcula las cifras del informe con código. La IA nunca escribe un número: usa marcadores {{clave}} que el backend
 * reemplaza con estos valores, así el informe coincide siempre con los registros.
 */
public final class ReportMetricsCalculator {
    public static final int READINGS_LIMIT = 5000;

    public record Input(String contenedor, String establecimiento, Long jornadaId, String jornadaObservaciones,
                        Instant from, Instant to, double rangeMin, double rangeMax, List<ReadingPoint> readings,
                        List<AlertRow> alerts, List<IncidentRow> incidents, List<LotRow> lots, List<DoseRow> doses,
                        List<ActionRow> actions, long gapSeconds, ZoneId zone) { }

    private ReportMetricsCalculator() { }

    public static ReportFacts compute(Input in) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("termo", in.contenedor());
        m.put("establecimiento", in.establecimiento() == null ? "—" : in.establecimiento());
        m.put("periodo.desde", IntelligenceTexts.dateTime(in.from(), in.zone()));
        m.put("periodo.hasta", IntelligenceTexts.dateTime(in.to(), in.zone()));
        m.put("periodo.horas", String.format(IntelligenceTexts.ES, "%.1f", Duration.between(in.from(), in.to()).toMinutes() / 60.0));

        List<ReadingPoint> readings = in.readings().stream().sorted(Comparator.comparing(ReadingPoint::at)).toList();
        m.put("temp.rango_min", IntelligenceTexts.temp(in.rangeMin()));
        m.put("temp.rango_max", IntelligenceTexts.temp(in.rangeMax()));
        m.put("temp.lecturas", String.valueOf(readings.size()));
        if (readings.isEmpty()) {
            for (String k : List.of("temp.min", "temp.max", "temp.promedio", "temp.pct_en_rango", "temp.minutos_fuera")) m.put(k, "—");
            m.put("temp.vacios", "—");
            m.put("temp.max_vacio_min", String.format(IntelligenceTexts.ES, "%.1f", Duration.between(in.from(), in.to()).toSeconds() / 60.0));
        } else {
            double min = Double.MAX_VALUE, max = -Double.MAX_VALUE, sum = 0;
            for (ReadingPoint p : readings) {
                min = Math.min(min, p.temperature());
                max = Math.max(max, p.temperature());
                sum += p.temperature();
            }
            double inRange = 0, total = 0, out = 0;
            int gaps = 0;
            long maxGap = Math.max(0, Duration.between(in.from(), readings.getFirst().at()).toSeconds());
            if (maxGap > in.gapSeconds()) gaps++;
            for (int i = 1; i < readings.size(); i++) {
                long dt = Duration.between(readings.get(i - 1).at(), readings.get(i).at()).toSeconds();
                maxGap = Math.max(maxGap, dt);
                if (dt > in.gapSeconds()) gaps++;
                double counted = Math.min(dt, in.gapSeconds());
                total += counted;
                double t = readings.get(i - 1).temperature();
                if (t < in.rangeMin() || t > in.rangeMax()) out += counted;
                else inRange += counted;
            }
            long tail = Math.max(0, Duration.between(readings.getLast().at(), in.to()).toSeconds());
            if (tail > in.gapSeconds()) gaps++;
            maxGap = Math.max(maxGap, tail);
            m.put("temp.min", IntelligenceTexts.temp(min));
            m.put("temp.max", IntelligenceTexts.temp(max));
            m.put("temp.promedio", IntelligenceTexts.temp(sum / readings.size()));
            m.put("temp.pct_en_rango", total == 0 ? "—" : String.format(IntelligenceTexts.ES, "%.1f", inRange / total * 100));
            m.put("temp.minutos_fuera", String.format(IntelligenceTexts.ES, "%.1f", out / 60.0));
            m.put("temp.vacios", String.valueOf(gaps));
            m.put("temp.max_vacio_min", String.format(IntelligenceTexts.ES, "%.1f", maxGap / 60.0));
        }

        List<AlertRow> alerts = in.alerts();
        m.put("alertas.total", String.valueOf(alerts.size()));
        m.put("alertas.criticas", count(alerts, a -> "CRITICAL".equals(a.severity())));
        m.put("alertas.abiertas", count(alerts, a -> !"RESOLVED".equals(a.status())));
        m.put("alertas.temperatura", count(alerts, a -> Set.of("OUT_OF_RANGE", "RAPID_CHANGE", "SENSOR_OFFLINE", "INVALID_READING").contains(a.type())));
        m.put("alertas.vencimiento", count(alerts, a -> Set.of("LOT_EXPIRING", "LOT_EXPIRED").contains(a.type())));
        m.put("alertas.preventivas", count(alerts, a -> "RISK_FORECAST".equals(a.type())));

        m.put("incidentes.total", String.valueOf(in.incidents().size()));
        m.put("incidentes.pendientes", count(in.incidents(), i -> !i.reviewed()));
        m.put("incidentes.revisados", count(in.incidents(), IncidentRow::reviewed));

        m.put("lotes.presentes", String.valueOf(in.lots().size()));
        m.put("lotes.ingresados", count(in.lots(), l -> within(l.registeredAt(), in.from(), in.to())));
        m.put("lotes.retirados", count(in.lots(), l -> within(l.closedAt(), in.from(), in.to())));
        m.put("lotes.descartados", count(in.lots(), l -> "DISCARDED".equals(l.status()) && within(l.closedAt(), in.from(), in.to())));

        m.put("dosis.total", in.doses().isEmpty() && in.jornadaId() == null ? "—"
                : String.valueOf(in.doses().stream().mapToInt(DoseRow::doses).sum()));
        List<ActionRow> actions = new ArrayList<>(in.actions());
        if (in.jornadaObservaciones() != null && !in.jornadaObservaciones().isBlank()) {
            actions.add(new ActionRow("jornada:" + in.jornadaId(), in.jornadaObservaciones(), in.to(), "Observaciones de cierre de la jornada"));
        }
        m.put("acciones.total", String.valueOf(actions.size()));

        List<String> pending = new ArrayList<>();
        for (IncidentRow i : in.incidents()) {
            if (!i.reviewed()) pending.add("Incidente " + i.id() + " (" + i.cause() + "): expediente pendiente de evaluación.");
        }
        for (AlertRow a : alerts) {
            if (!"RESOLVED".equals(a.status())) pending.add("Alerta " + a.id() + " abierta: " + a.title() + ".");
        }

        List<String> refs = new ArrayList<>();
        alerts.forEach(a -> refs.add(a.ref()));
        in.incidents().forEach(i -> refs.add(i.ref()));
        in.lots().forEach(l -> refs.add(l.ref()));
        if (in.jornadaId() != null) refs.add("jornada:" + in.jornadaId());

        return new ReportFacts(m, alerts, in.incidents(), in.lots(), in.doses(), actions, pending, refs,
                readings.size() >= READINGS_LIMIT);
    }

    private static boolean within(Instant at, Instant from, Instant to) {
        return at != null && !at.isBefore(from) && !at.isAfter(to);
    }

    private static <T> String count(List<T> list, java.util.function.Predicate<T> p) {
        return String.valueOf(list.stream().filter(p).count());
    }
}
