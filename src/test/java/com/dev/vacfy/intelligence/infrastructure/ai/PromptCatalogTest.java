package com.dev.vacfy.intelligence.infrastructure.ai;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiTask;
import com.dev.vacfy.intelligence.domain.model.valueobjects.FactKey;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class PromptCatalogTest {
    private final PromptCatalog catalog = new PromptCatalog();

    @Test
    void everyTaskHasPromptAndSchema() {
        for (AiTask task : AiTask.values()) {
            PromptCatalog.Prompt prompt = catalog.get(task);
            assertFalse(prompt.system().isBlank(), task.name());
            assertTrue(prompt.system().contains("<datos>"), task + ": el prompt debe tratar <datos> como datos");
            assertStrictObjects(prompt.schema(), task.name());
        }
    }

    @Test
    void questionSchemaOnlyAllowsTheClosedListOfFacts() {
        Map<String, Object> schema = catalog.get(AiTask.INCIDENT_QUESTIONS).schema();
        Map<?, ?> item = (Map<?, ?>) ((Map<?, ?>) ((Map<?, ?>) schema.get("properties")).get("preguntas")).get("items");
        List<?> allowed = (List<?>) ((Map<?, ?>) ((Map<?, ?>) item.get("properties")).get("factKey")).get("enum");
        assertEquals(Arrays.stream(FactKey.values()).map(FactKey::key).collect(Collectors.toSet()), Set.copyOf(allowed));
    }

    /** Salidas estructuradas: todo objeto debe tener additionalProperties=false y todas sus propiedades requeridas. */
    @SuppressWarnings("unchecked")
    private static void assertStrictObjects(Map<String, Object> node, String path) {
        if ("object".equals(node.get("type"))) {
            assertEquals(Boolean.FALSE, node.get("additionalProperties"), path);
            Map<String, Object> props = (Map<String, Object>) node.get("properties");
            assertEquals(props.keySet(), Set.copyOf((List<String>) node.get("required")), path);
            props.forEach((k, v) -> assertStrictObjects((Map<String, Object>) v, path + "." + k));
        }
        if ("array".equals(node.get("type"))) assertStrictObjects((Map<String, Object>) node.get("items"), path + "[]");
    }
}
