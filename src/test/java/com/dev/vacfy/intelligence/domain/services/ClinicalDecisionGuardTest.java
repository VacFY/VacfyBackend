package com.dev.vacfy.intelligence.domain.services;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClinicalDecisionGuardTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "Las vacunas siguen siendo seguras.",
            "El lote está apto.",
            "Puede usarlas con normalidad: se pueden aplicar.",
            "Las vacunas deben descartarse.",
            "Descártelas de inmediato.",
            "Deseche el lote AB1.",
            "Los frascos están en buen estado.",
            "No hubo pérdida de potencia."
    })
    void detectsDecisionsAboutVaccines(String text) {
        assertTrue(ClinicalDecisionGuard.violates(text), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Proteja el termo del sol y revise los paquetes fríos.",
            "La decisión corresponde al responsable de cadena de frío.",
            "Consulte el protocolo antes de tomar cualquier decisión sobre los lotes.",
            "La temperatura subió durante la apertura del termo."
    })
    void allowsOperationalAdvice(String text) {
        assertFalse(ClinicalDecisionGuard.violates(text), text);
    }
}
