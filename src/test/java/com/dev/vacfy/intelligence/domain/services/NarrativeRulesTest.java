package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.ReportFacts;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.SectionKey;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NarrativeRulesTest {
    private static final Map<String, String> METRICS = Map.of("temp.max", "9,4", "alertas.total", "2", "termo", "001");
    private static final Set<String> KEYS = METRICS.keySet();

    @Test
    void numbersComeOnlyFromPlaceholders() {
        assertDoesNotThrow(() -> NarrativeRules.validateGenerated(
                "En el termo 001 la máxima fue {{temp.max}} °C y hubo {{alertas.total}} alertas.", KEYS, "001"));
        assertThrows(IllegalArgumentException.class, () -> NarrativeRules.validateGenerated(
                "Se aplicaron 120 dosis durante la jornada.", KEYS, "001"));
        assertThrows(IllegalArgumentException.class, () -> NarrativeRules.validateGenerated(
                "La alerta empezó a las 14:05.", KEYS, "001"));
    }

    @Test
    void unknownPlaceholdersAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> NarrativeRules.validateGenerated("Dosis: {{dosis.inventadas}}.", KEYS, "001"));
        assertThrows(IllegalArgumentException.class, () -> NarrativeRules.validateHuman("Dosis: {{dosis.inventadas}}.", KEYS));
    }

    @Test
    void clinicalDecisionsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> NarrativeRules.validateGenerated(
                "Los lotes están en buen estado y pueden usarse.", KEYS, "001"));
    }

    @Test
    void staffCorrectionsMayContainNumbers() {
        assertDoesNotThrow(() -> NarrativeRules.validateHuman("Se cambiaron 2 paquetes fríos a las 14:10.", KEYS));
    }

    @Test
    void rendersPlaceholdersWithBackendValues() {
        assertEquals("Máxima 9,4 °C, 2 alertas.", NarrativeRules.render("Máxima {{temp.max}} °C, {{ alertas.total }} alertas.", METRICS));
    }

    @Test
    void templatesOnlyUseKnownPlaceholders() {
        Map<String, String> metrics = ReportMetricsCalculatorTest.sampleFacts().metrics();
        ReportFacts facts = ReportMetricsCalculatorTest.sampleFacts();
        for (SectionKey key : SectionKey.values()) {
            String text = NarrativeRules.template(key, facts);
            assertDoesNotThrow(() -> NarrativeRules.validateHuman(text, metrics.keySet()), key.name());
            assertFalse(NarrativeRules.render(text, metrics).contains("{{"), key.name());
        }
        assertEquals(List.of(), NarrativeRules.knownRefs(List.of("alerta:999"), facts.refs()));
    }
}
