package com.dev.vacfy.intelligence.domain.services;

import java.util.List;

/**
 * Procedimientos preventivos que sugiere el pronóstico. Se guardan como documentos versionados del catálogo de
 * protocolos; estos textos son solo la versión 1 en BORRADOR (los que tenía la app móvil) hasta que el personal
 * de salud los revise y apruebe.
 */
public final class PreventiveProcedures {
    public static final String SIN_DATOS = "PRE-SIN-DATOS";
    public static final String FRIO = "PRE-FRIO";
    public static final String CALOR = "PRE-CALOR";
    public static final String APERTURAS = "PRE-APERTURAS";
    public static final String NORMAL = "PRE-NORMAL";

    public record Seed(String code, String title, String content) { }

    public static final List<Seed> SEEDS = List.of(
            new Seed(SIN_DATOS, "Sin lecturas suficientes para pronosticar",
                    "Aún no hay lecturas suficientes para pronosticar. Mantenga el sensor encendido y espere unos minutos."),
            new Seed(FRIO, "Tendencia hacia el límite inferior (riesgo de congelación)",
                    "Revise que los paquetes fríos no estén en contacto directo con las vacunas. Sepárelos con material aislante y vuelva a medir."),
            new Seed(CALOR, "Tendencia hacia el límite superior (calentamiento)",
                    "Proteja el termo del sol, verifique que quede bien cerrado y revise los paquetes fríos. "
                            + "Si la temperatura sigue subiendo, muévalo a un lugar fresco."),
            new Seed(APERTURAS, "Oscilaciones compatibles con aperturas del termo",
                    "Se detectaron varias oscilaciones compatibles con aperturas. Confirme el cierre y evite abrir el termo sin necesidad."),
            new Seed(NORMAL, "Sin señal de riesgo",
                    "Sin señal de riesgo en los próximos minutos. Mantenga el termo cerrado y fuera del sol."));

    private PreventiveProcedures() { }
}
