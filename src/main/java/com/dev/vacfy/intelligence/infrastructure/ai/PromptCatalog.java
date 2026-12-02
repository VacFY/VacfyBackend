package com.dev.vacfy.intelligence.infrastructure.ai;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiTask;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prompts y esquemas versionados: resources/intelligence/prompts/{name}.v{version}.md (instrucciones del sistema)
 * y {name}.v{version}.schema.json (JSON Schema de la salida). Cambiar un prompt = nueva versión en AiTask.
 */
@Component
public class PromptCatalog {
    private static final String BASE = "intelligence/prompts/";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record Prompt(String system, Map<String, Object> schema) { }

    private final Map<AiTask, Prompt> cache = new ConcurrentHashMap<>();

    public Prompt get(AiTask task) {
        return cache.computeIfAbsent(task, PromptCatalog::load);
    }

    private static Prompt load(AiTask task) {
        String stem = BASE + task.promptName() + ".v" + task.version();
        String system = read(stem + ".md");
        try {
            Map<String, Object> schema = MAPPER.readValue(read(stem + ".schema.json"), new TypeReference<>() { });
            return new Prompt(system, schema);
        } catch (IOException e) {
            throw new UncheckedIOException("Esquema inválido: " + stem + ".schema.json", e);
        }
    }

    private static String read(String path) {
        try (InputStream in = PromptCatalog.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("No existe el recurso " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
