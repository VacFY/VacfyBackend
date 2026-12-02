package com.dev.vacfy.intelligence.domain.services;

import com.dev.vacfy.intelligence.domain.model.valueobjects.FactKey;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.AnswerType;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.IncidentCause;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.QuestionOrigin;
import com.dev.vacfy.intelligence.domain.services.QuestionPlanner.QuestionDraft;
import com.dev.vacfy.intelligence.domain.services.QuestionPlanner.SuggestedQuestion;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuestionPlannerTest {

    @Test
    void bankSkipsAskedFactsAndFactsThatDoNotApply() {
        List<QuestionDraft> drafts = QuestionPlanner.fromBank(IncidentCause.CALOR, EnumSet.of(FactKey.TERMO_ABIERTO), 10);
        assertFalse(drafts.stream().anyMatch(d -> d.factKey() == FactKey.TERMO_ABIERTO));
        assertFalse(drafts.stream().anyMatch(d -> d.factKey() == FactKey.CONTACTO_PAQUETES)); // es de frío
        assertTrue(drafts.stream().anyMatch(d -> d.factKey() == FactKey.EXPOSICION_SOLAR));
        assertTrue(drafts.stream().allMatch(d -> d.origin() == QuestionOrigin.BANCO));
    }

    @Test
    void bankForMissingDataAsksAboutTheSensor() {
        List<FactKey> keys = QuestionPlanner.fromBank(IncidentCause.SIN_DATOS, EnumSet.noneOf(FactKey.class), 10).stream()
                .map(QuestionDraft::factKey).toList();
        assertTrue(keys.contains(FactKey.SENSOR_ENERGIA));
        assertFalse(keys.contains(FactKey.EXPOSICION_SOLAR));
    }

    @Test
    void aiSuggestionsCannotRepeatInventOrDecide() {
        List<SuggestedQuestion> suggested = List.of(
                new SuggestedQuestion("termo_abierto", "¿Se abrió el termo a las 14:00?", "SI_NO", List.of(), "ya preguntado"),
                new SuggestedQuestion("dato_inventado", "¿Algo?", "SI_NO", List.of(), null),
                new SuggestedQuestion("exposicion_solar", "¿El termo estuvo al sol?", "SI_NO", List.of(), "calor"),
                new SuggestedQuestion("exposicion_solar", "¿Otra vez al sol?", "SI_NO", List.of(), "duplicado"),
                new SuggestedQuestion("aperturas", "¿Cuántas veces?", "OPCION", List.of("Una"), "pocas opciones"),
                new SuggestedQuestion("en_traslado", "¿Las vacunas se pueden usar todavía?", "SI_NO", List.of(), "clínica"),
                new SuggestedQuestion("ubicacion_termo", "¿Dónde estaba el termo?", "TEXTO", List.of(), "ubicación"));
        List<QuestionDraft> accepted = QuestionPlanner.acceptSuggested(suggested, EnumSet.of(FactKey.TERMO_ABIERTO), 3);
        assertEquals(List.of(FactKey.EXPOSICION_SOLAR, FactKey.UBICACION), accepted.stream().map(QuestionDraft::factKey).toList());
        assertTrue(accepted.stream().allMatch(d -> d.origin() == QuestionOrigin.IA));
    }

    @Test
    void respectsTheTurnLimit() {
        List<SuggestedQuestion> suggested = List.of(
                new SuggestedQuestion("exposicion_solar", "¿El termo estuvo al sol?", "SI_NO", List.of(), null),
                new SuggestedQuestion("tapa_cerrada", "¿La tapa quedó cerrada?", "SI_NO", List.of(), null));
        assertEquals(1, QuestionPlanner.acceptSuggested(suggested, EnumSet.noneOf(FactKey.class), 1).size());
    }

    @Test
    void normalizesAnswers() {
        assertEquals("Sí", QuestionPlanner.normalizeAnswer(AnswerType.SI_NO, List.of(), "si"));
        assertEquals("No sé", QuestionPlanner.normalizeAnswer(AnswerType.SI_NO, List.of(), "No sé"));
        assertEquals("4 a 10", QuestionPlanner.normalizeAnswer(AnswerType.OPCION, FactKey.APERTURAS.options(), "4 A 10"));
        assertTrue(QuestionPlanner.isUnknown("No sé"));
        assertThrows(IllegalArgumentException.class, () -> QuestionPlanner.normalizeAnswer(AnswerType.SI_NO, List.of(), "tal vez"));
        assertThrows(IllegalArgumentException.class, () -> QuestionPlanner.normalizeAnswer(AnswerType.OPCION, List.of("Sí", "No"), "Quizá"));
        assertThrows(IllegalArgumentException.class, () -> QuestionPlanner.normalizeAnswer(AnswerType.TEXTO, List.of(), " "));
    }
}
