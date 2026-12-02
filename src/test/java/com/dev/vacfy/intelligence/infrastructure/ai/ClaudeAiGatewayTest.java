package com.dev.vacfy.intelligence.infrastructure.ai;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiRequest;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiResult;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiTask;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs.PredictExplanationOutput;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.AiInteractionRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClaudeAiGatewayTest {
    private final AiInteractionRepository repository = mock(AiInteractionRepository.class);

    private static AiProperties props(String provider, String key) {
        return props(provider, key, 0);
    }

    private static AiProperties props(String provider, String key, double budget) {
        return new AiProperties(provider, key, "claude-opus-5-5", Duration.ofSeconds(30), 1, 30, true, budget, 4.0, 20.0);
    }

    @Test
    void stopsCallingTheProviderWhenTheMonthlyBudgetIsReached() {
        // 100 000 tokens de entrada (US$ 0,40) + 200 000 de salida (US$ 4,00) = US$ 4,40 gastados
        when(repository.sumInputTokensSince(any())).thenReturn(100_000L);
        when(repository.sumOutputTokensSince(any())).thenReturn(200_000L);
        ClaudeAiGateway gateway = new ClaudeAiGateway(props("anthropic", "sk-ant-x", 4.0), new PromptCatalog(), repository, Clock.systemUTC());
        AiResult<PredictExplanationOutput> result = gateway.generate(
                new AiRequest(AiTask.PREDICT_EXPLAIN, Map.of("termo", "001"), "u1", "PREDICTION", "001"), PredictExplanationOutput.class);
        assertEquals(AiResult.Status.BUDGET_EXHAUSTED, result.status());
        verify(repository, never()).save(any());
        assertEquals(4.4, gateway.status().spentThisMonthUsd(), 1e-9);
        assertEquals(4.0, gateway.status().budgetUsd());
    }

    @Test
    void ifTheSpendCannotBeReadTheBudgetIsProtected() {
        when(repository.sumInputTokensSince(any())).thenThrow(new IllegalStateException("sin base de datos"));
        ClaudeAiGateway gateway = new ClaudeAiGateway(props("anthropic", "sk-ant-x", 4.5), new PromptCatalog(), repository, Clock.systemUTC());
        AiResult<PredictExplanationOutput> result = gateway.generate(
                new AiRequest(AiTask.PREDICT_EXPLAIN, Map.of("termo", "001"), "u1", "PREDICTION", "001"), PredictExplanationOutput.class);
        assertEquals(AiResult.Status.BUDGET_EXHAUSTED, result.status());
        verify(repository, never()).save(any());
    }

    @Test
    void costUsesTheConfiguredPrices() {
        assertEquals(0.024, props("anthropic", "k").costUsd(1_000, 1_000), 1e-12);
    }

    @Test
    void withoutKeyEverythingFallsBackWithoutCallingTheProvider() {
        ClaudeAiGateway gateway = new ClaudeAiGateway(props("anthropic", " "), new PromptCatalog(), repository, Clock.systemUTC());
        AiResult<PredictExplanationOutput> result = gateway.generate(
                new AiRequest(AiTask.PREDICT_EXPLAIN, Map.of("termo", "001"), "u1", "PREDICTION", "001"), PredictExplanationOutput.class);
        assertEquals(AiResult.Status.DISABLED, result.status());
        assertFalse(result.isOk());
        assertFalse(gateway.status().enabled());
        assertEquals("Falta AI_API_KEY en el servidor.", gateway.status().reason());
        verifyNoInteractions(repository);
    }

    @Test
    void providerNoneDisablesTheAi() {
        ClaudeAiGateway gateway = new ClaudeAiGateway(props("none", "sk-ant-secret"), new PromptCatalog(), repository, Clock.systemUTC());
        assertFalse(gateway.status().enabled());
        assertNull(gateway.status().model());
    }

    @Test
    void theKeyNeverAppearsInLogsOrStatus() {
        AiProperties properties = props("anthropic", "sk-ant-very-secret");
        assertFalse(properties.toString().contains("sk-ant"));
        ClaudeAiGateway gateway = new ClaudeAiGateway(properties, new PromptCatalog(), repository, Clock.systemUTC());
        assertFalse(gateway.status().toString().contains("sk-ant"));
    }

    @Test
    void rateLimiterAllowsAtMostTheHourlyQuota() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);
        AiRateLimiter limiter = new AiRateLimiter(2, clock);
        assertTrue(limiter.tryAcquire("u1"));
        assertTrue(limiter.tryAcquire("u1"));
        assertFalse(limiter.tryAcquire("u1"));
        assertTrue(limiter.tryAcquire("u2"));
        assertTrue(new AiRateLimiter(0, clock).tryAcquire("u1"));
    }

    @Test
    void explanationOutputIsValidatedBeforeUse() {
        assertDoesNotThrow(() -> new PredictExplanationOutput("La temperatura sube.", List.of("Proteja el termo del sol."), true).validate());
        assertThrows(IllegalArgumentException.class,
                () -> new PredictExplanationOutput("Las vacunas siguen siendo seguras.", List.of("Nada."), false).validate());
        assertThrows(IllegalArgumentException.class, () -> new PredictExplanationOutput("Ok.", List.of(), false).validate());
    }
}
