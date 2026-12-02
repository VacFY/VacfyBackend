package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.services.AnalysisRules.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AnalysisRulesTest {
    private static final Instant T1 = Instant.parse("2026-12-02T14:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-02T14:05:00Z");
    private static final Map<String, Instant> EVIDENCE = Map.of("E1", T2, "E2", T1, "E3", T2);
    private static final Map<String, String> FRAGMENTS = Map.of("F7", "NTS-CADENA-FRIO v2 · Transporte");

    @Test
    void everyHypothesisMustCiteExistingEvidence() {
        Suggested s = new Suggested(List.of(
                new Hypothesis("Podría deberse a una apertura prolongada.", List.of("E1", "E99"), List.of("E77"), "ALTA"),
                new Hypothesis("Es compatible con exposición solar.", List.of("E50"), List.of(), "MEDIA"),
                new Hypothesis("Las vacunas pueden usarse sin problema.", List.of("E1"), List.of(), "BAJA")),
                List.of(), List.of(), List.of(), List.of());
        Analysis a = AnalysisRules.sanitize(s, EVIDENCE, FRAGMENTS);
        assertEquals(1, a.hypotheses().size());
        Hypothesis h = a.hypotheses().getFirst();
        assertEquals(List.of("E1"), h.supporting());
        assertTrue(h.contradicting().isEmpty());
        assertEquals("BAJA", h.confidence()); // ALTA no existe: nunca se confirma
    }

    @Test
    void timelineTakesTimesFromEvidenceAndIsSorted() {
        Suggested s = new Suggested(List.of(), List.of(), List.of(),
                List.of(new TimelineItem(null, "La temperatura subió.", List.of("E1")),
                        new TimelineItem(null, "Se abrió la alerta.", List.of("E2")),
                        new TimelineItem(null, "Hecho sin evidencia.", List.of("E40"))),
                List.of());
        Analysis a = AnalysisRules.sanitize(s, EVIDENCE, FRAGMENTS);
        assertEquals(2, a.timeline().size());
        assertEquals(T1, a.timeline().getFirst().at());
        assertEquals("Se abrió la alerta.", a.timeline().getFirst().fact());
    }

    @Test
    void theFirstCitedEvidenceSetsTheMoment() {
        Suggested s = new Suggested(List.of(), List.of(), List.of(),
                List.of(new TimelineItem(null, "La temperatura volvió al rango.", List.of("E3", "E2"))), List.of());
        assertEquals(T2, AnalysisRules.sanitize(s, EVIDENCE, FRAGMENTS).timeline().getFirst().at());
    }

    @Test
    void onlyProvidedFragmentsAreSources() {
        Suggested s = new Suggested(List.of(), List.of(), List.of("¿Se abrió el termo?"), List.of(), List.of("F7", "F8", "F7"));
        Analysis a = AnalysisRules.sanitize(s, EVIDENCE, FRAGMENTS);
        assertEquals(1, a.sources().size());
        assertEquals("NTS-CADENA-FRIO v2 · Transporte", a.sources().getFirst().citation());
        assertEquals(List.of("¿Se abrió el termo?"), a.unknowns());
    }
}
