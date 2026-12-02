package com.dev.vacfy.intelligence.domain.services;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Textos fijos que agrega el backend (no la IA) y formato de fechas para el personal. Mismo locale que AlertTexts (coma decimal). */
public final class IntelligenceTexts {
    public static final Locale ES = Locale.forLanguageTag("es");

    public static final String FORECAST_DISCLAIMER = "Pronóstico estadístico, no una garantía de lo que pasará. "
            + "No decide si una vacuna es segura o descartable: siga el protocolo y consulte al responsable de cadena de frío.";

    public static final String INCIDENT_DISCLAIMER = "Expediente preliminar para revisión humana. Las hipótesis no están "
            + "confirmadas y no demuestran causalidad. Este expediente no autoriza utilizar ni descartar vacunas: "
            + "esa decisión corresponde al protocolo oficial y al responsable de cadena de frío.";

    public static final String REPORT_DISCLAIMER = "Informe generado a partir de los registros de VacTy. Las cifras las "
            + "calcula el sistema; los incidentes pendientes no están evaluados. No autoriza utilizar ni descartar vacunas.";

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", ES);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", ES);

    private IntelligenceTexts() { }

    public static String dateTime(Instant at, ZoneId zone) {
        return at == null ? "—" : DATE_TIME.format(at.atZone(zone));
    }

    public static String time(Instant at, ZoneId zone) {
        return at == null ? "—" : TIME.format(at.atZone(zone));
    }

    /** 1 decimal con coma: "8,4". */
    public static String temp(Double value) {
        return value == null ? "—" : String.format(ES, "%.1f", value);
    }
}
