package com.dev.vacfy.intelligence.infrastructure.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.*;
import com.anthropic.models.messages.*;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.*;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiResult.Status;
import com.dev.vacfy.intelligence.application.internal.support.Json;
import com.dev.vacfy.intelligence.domain.model.aggregates.AiInteraction;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.AiInteractionRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI Gateway con Claude (API de Anthropic, SDK oficial). Salida estructurada con el JSON Schema versionado de cada
 * tarea, validación propia antes de devolverla, cuota por usuario, reintentos limitados del SDK y auditoría en
 * ai_interactions. Si el modelo declina una solicitud, el servidor puede responder con el modelo de respaldo
 * (parámetro {@code fallbacks}); si el proveedor no lo acepta, se desactiva y se sigue sin él.
 */
public class ClaudeAiGateway implements AiGateway {
    private static final Logger LOGGER = LoggerFactory.getLogger(ClaudeAiGateway.class);
    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";
    private static final String DATA_OPEN = "<datos>\n";
    private static final String DATA_CLOSE = "\n</datos>\n\nResponde solo con el objeto JSON pedido.";

    private final AiProperties props;
    private final PromptCatalog prompts;
    private final AiInteractionRepository interactions;
    private final AiRateLimiter rateLimiter;
    private final Clock clock;
    private volatile AnthropicClient client;
    private volatile boolean fallbackEnabled;

    public ClaudeAiGateway(AiProperties props, PromptCatalog prompts, AiInteractionRepository interactions, Clock clock) {
        this.props = props;
        this.prompts = prompts;
        this.interactions = interactions;
        this.clock = clock;
        this.rateLimiter = new AiRateLimiter(props.maxRequestsPerUserHour(), clock);
        this.fallbackEnabled = props.refusalFallback();
        if (props.enabled()) {
            LOGGER.info("VacTy Intelligence: IA activa ({})", props);
        } else {
            LOGGER.info("VacTy Intelligence: IA desactivada. {} Todo funciona con plantillas.", props.disabledReason());
        }
    }

    @Override
    public AiStatus status() {
        Double spent = null;
        if (props.enabled()) {
            try {
                spent = Math.round(spentThisMonthUsd() * 10_000) / 10_000.0;
            } catch (RuntimeException e) {
                LOGGER.warn("No se pudo calcular el gasto de IA del mes");
            }
        }
        return new AiStatus(props.enabled(), props.provider(), props.enabled() ? props.model() : null, props.disabledReason(),
                props.budgetUsd() > 0 ? props.budgetUsd() : null, spent);
    }

    @Override
    public <T> AiResult<T> generate(AiRequest request, Class<T> outputType) {
        AiTask task = request.task();
        String promptVersion = task.promptVersion();
        if (!props.enabled()) {
            return AiResult.failed(Status.DISABLED, promptVersion, null, "La IA no está configurada en el servidor.");
        }
        if (props.budgetUsd() > 0 && budgetExhausted()) {
            LOGGER.warn("Presupuesto de IA del mes agotado (US$ {}): se usan plantillas", props.budgetUsd());
            return AiResult.failed(Status.BUDGET_EXHAUSTED, promptVersion, null,
                    "Se alcanzó el presupuesto mensual de IA del servidor. Se muestra la versión sin IA.");
        }
        if (!rateLimiter.tryAcquire(request.userId())) {
            return AiResult.failed(Status.RATE_LIMITED, promptVersion, null,
                    "Superó el límite de " + props.maxRequestsPerUserHour() + " solicitudes de IA por hora.");
        }

        String factsJson = Json.write(request.facts());
        AiInteraction interaction = interactions.save(new AiInteraction(task.name(), promptVersion, request.subjectType(),
                request.subjectId(), request.userId(), Json.sha256(factsJson), factsJson, clock.instant()));
        long start = System.nanoTime();
        String model = null;
        Long inputTokens = null;
        Long outputTokens = null;
        try {
            Message message = call(task, factsJson);
            model = message.model().asString();
            inputTokens = message.usage().inputTokens();
            outputTokens = message.usage().outputTokens();
            StopReason stop = message.stopReason().orElse(null);
            if (StopReason.REFUSAL.equals(stop)) {
                return finish(interaction, start, Status.REFUSED, model, null, inputTokens, outputTokens, "refusal",
                        "El modelo no respondió a esta solicitud.", promptVersion);
            }
            if (StopReason.MAX_TOKENS.equals(stop)) {
                return finish(interaction, start, Status.INVALID_OUTPUT, model, null, inputTokens, outputTokens, "max_tokens",
                        "La respuesta de la IA quedó incompleta.", promptVersion);
            }
            String text = message.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(TextBlock::text)
                    .collect(Collectors.joining());
            T value = Json.read(text, outputType);
            if (value instanceof AiOutput output) output.validate();
            AiResult<T> result = new AiResult<>(Status.OK, value, model, promptVersion, interaction.getId(), null);
            interaction.complete(Status.OK.name(), model, Json.write(value), inputTokens, outputTokens, elapsed(start), null);
            interactions.save(interaction);
            return result;
        } catch (JsonProcessingException | IllegalArgumentException e) {
            return finish(interaction, start, Status.INVALID_OUTPUT, model, null, inputTokens, outputTokens,
                    "salida inválida: " + e.getMessage(), "La respuesta de la IA no pasó la validación.", promptVersion);
        } catch (UnauthorizedException | PermissionDeniedException e) {
            LOGGER.error("La API key de IA fue rechazada por el proveedor ({}). Revise AI_API_KEY.", e.statusCode());
            return finish(interaction, start, Status.ERROR, model, null, null, null, "auth " + e.statusCode(),
                    "La API key de IA no es válida o no tiene permisos.", promptVersion);
        } catch (RateLimitException e) {
            return finish(interaction, start, Status.UNAVAILABLE, model, null, null, null, "rate_limit",
                    "El proveedor de IA está limitando las solicitudes. Intente en unos minutos.", promptVersion);
        } catch (AnthropicServiceException e) {
            boolean serverSide = e.statusCode() >= 500;
            return finish(interaction, start, serverSide ? Status.UNAVAILABLE : Status.ERROR, model, null, null, null,
                    "http " + e.statusCode(), serverSide ? "El proveedor de IA no está disponible en este momento."
                            : "El proveedor de IA rechazó la solicitud (" + e.statusCode() + ").", promptVersion);
        } catch (AnthropicIoException e) {
            return finish(interaction, start, Status.UNAVAILABLE, model, null, null, null, "io",
                    "No se pudo conectar con el proveedor de IA o no respondió a tiempo.", promptVersion);
        } catch (RuntimeException e) {
            LOGGER.warn("Error inesperado en la tarea {}: {}", task, e.getClass().getSimpleName());
            return finish(interaction, start, Status.ERROR, model, null, null, null, e.getClass().getSimpleName(),
                    "Error inesperado al consultar la IA.", promptVersion);
        }
    }

    @Override
    public void markRejected(Long interactionId, String reason) {
        if (interactionId == null) return;
        interactions.findById(interactionId).ifPresent(i -> {
            i.reject(reason);
            interactions.save(i);
        });
    }

    // ---------------------------------------------------------------------------------------------

    /** Gasto estimado del mes calendario (UTC) con los tokens auditados y los precios configurados. */
    double spentThisMonthUsd() {
        Instant since = YearMonth.now(clock.withZone(ZoneOffset.UTC)).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Long input = interactions.sumInputTokensSince(since);
        Long output = interactions.sumOutputTokensSince(since);
        return props.costUsd(input == null ? 0 : input, output == null ? 0 : output);
    }

    /** Si no se puede leer el gasto, no se arriesga el presupuesto: se considera agotado. */
    private boolean budgetExhausted() {
        try {
            return spentThisMonthUsd() >= props.budgetUsd();
        } catch (RuntimeException e) {
            LOGGER.warn("No se pudo verificar el gasto de IA; no se llama al proveedor");
            return true;
        }
    }

    private Message call(AiTask task, String factsJson) {
        try {
            return client().messages().create(params(task, factsJson, fallbackEnabled));
        } catch (BadRequestException e) {
            if (fallbackEnabled && String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT).contains("fallback")) {
                fallbackEnabled = false;
                LOGGER.warn("El proveedor no aceptó el modelo de respaldo ('fallbacks'); se desactiva y se reintenta sin él.");
                return client().messages().create(params(task, factsJson, false));
            }
            throw e;
        }
    }

    private MessageCreateParams params(AiTask task, String factsJson, boolean withFallback) {
        PromptCatalog.Prompt prompt = prompts.get(task);
        Map<String, JsonValue> schema = prompt.schema().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> JsonValue.from(e.getValue())));
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(props.model())
                .maxTokens(task.maxTokens())
                .system(prompt.system())
                .addUserMessage(DATA_OPEN + factsJson + DATA_CLOSE)
                .outputConfig(OutputConfig.builder()
                        .effort("medium".equals(task.effort()) ? OutputConfig.Effort.MEDIUM : OutputConfig.Effort.LOW)
                        .format(JsonOutputFormat.builder()
                                .schema(JsonOutputFormat.Schema.builder().additionalProperties(schema).build())
                                .build())
                        .build());
        if (withFallback) {
            builder.putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                    .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }
        return builder.build();
    }

    private AnthropicClient client() {
        AnthropicClient current = client;
        if (current == null) {
            synchronized (this) {
                if (client == null) {
                    client = AnthropicOkHttpClient.builder()
                            .apiKey(props.apiKey())
                            .timeout(props.timeout())
                            .maxRetries(Math.max(0, props.maxRetries()))
                            .build();
                }
                current = client;
            }
        }
        return current;
    }

    private <T> AiResult<T> finish(AiInteraction interaction, long start, Status status, String model, String output,
                                   Long inputTokens, Long outputTokens, String error, String userMessage, String promptVersion) {
        try {
            interaction.complete(status.name(), model, output, inputTokens, outputTokens, elapsed(start), error);
            interactions.save(interaction);
        } catch (RuntimeException e) {
            LOGGER.warn("No se pudo guardar la auditoría de IA {}", interaction.getId());
        }
        LOGGER.info("IA {} -> {} ({} ms)", interaction.getTask(), status, elapsed(start));
        return AiResult.failed(status, promptVersion, interaction.getId(), userMessage);
    }

    private static long elapsed(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
