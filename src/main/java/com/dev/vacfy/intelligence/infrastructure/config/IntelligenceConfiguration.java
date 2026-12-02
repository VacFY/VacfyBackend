package com.dev.vacfy.intelligence.infrastructure.config;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiGateway;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.PredictSettings;
import com.dev.vacfy.intelligence.domain.services.ForecastAdvisoryPolicy;
import com.dev.vacfy.intelligence.domain.services.PredictiveEngine;
import com.dev.vacfy.intelligence.infrastructure.ai.AiProperties;
import com.dev.vacfy.intelligence.infrastructure.ai.ClaudeAiGateway;
import com.dev.vacfy.intelligence.infrastructure.ai.PromptCatalog;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.AiInteractionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

import java.time.Clock;
import java.time.Duration;

/** Beans de VacTy Intelligence. Los umbrales están en application.yaml (vacty.ai.* y vacty.intelligence.*). */
@Configuration
@EnableAsync
public class IntelligenceConfiguration {

    @Bean
    public AiProperties aiProperties(@Value("${vacty.ai.provider:anthropic}") String provider,
                                     @Value("${vacty.ai.api-key:}") String apiKey,
                                     @Value("${vacty.ai.model:claude-opus-5-5}") String model,
                                     @Value("${vacty.ai.timeout-seconds:40}") long timeoutSeconds,
                                     @Value("${vacty.ai.max-retries:1}") int maxRetries,
                                     @Value("${vacty.ai.max-requests-per-user-hour:30}") int maxPerUserHour,
                                     @Value("${vacty.ai.refusal-fallback:true}") boolean refusalFallback,
                                     @Value("${vacty.ai.monthly-budget-usd:0}") double budgetUsd,
                                     @Value("${vacty.ai.price-input-per-mtok:4.0}") double priceInput,
                                     @Value("${vacty.ai.price-output-per-mtok:20.0}") double priceOutput) {
        return new AiProperties(provider == null ? "none" : provider.trim(), apiKey == null ? null : apiKey.trim(),
                model == null || model.isBlank() ? "claude-opus-5-5" : model.trim(),
                Duration.ofSeconds(Math.max(5, timeoutSeconds)), maxRetries, maxPerUserHour, refusalFallback,
                Math.max(0, budgetUsd), priceInput, priceOutput);
    }

    @Bean
    public AiGateway aiGateway(AiProperties properties, PromptCatalog prompts, AiInteractionRepository interactions) {
        return new ClaudeAiGateway(properties, prompts, interactions, Clock.systemUTC());
    }

    @Bean
    public PredictiveEngine predictiveEngine(@Value("${vacty.intelligence.predict.window-minutes:15}") int windowMinutes,
                                             @Value("${vacty.intelligence.predict.min-points:6}") int minPoints,
                                             @Value("${vacty.intelligence.predict.min-span-seconds:120}") int minSpanSeconds,
                                             @Value("${vacty.intelligence.predict.change-threshold:0.12}") double changeThreshold,
                                             @Value("${vacty.intelligence.predict.min-slope:0.04}") double minSlope,
                                             @Value("${vacty.intelligence.predict.fast-cross-minutes:10}") double fastCross,
                                             @Value("${vacty.intelligence.predict.medium-cross-minutes:25}") double mediumCross) {
        PredictSettings defaults = PredictSettings.defaults();
        return new PredictiveEngine(new PredictSettings(windowMinutes, minPoints, minSpanSeconds, changeThreshold, minSlope,
                fastCross, mediumCross, defaults.minConfidenceFast(), defaults.minConfidenceHigh()));
    }

    @Bean
    public ForecastAdvisoryPolicy forecastAdvisoryPolicy(@Value("${vacty.intelligence.predict.advisory-open-after:3}") int openAfter,
                                                         @Value("${vacty.intelligence.predict.advisory-close-after:3}") int closeAfter) {
        return new ForecastAdvisoryPolicy(openAfter, closeAfter);
    }
}
