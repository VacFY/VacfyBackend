package com.dev.vacfy.intelligence.infrastructure.ai;

import java.time.Duration;

/**
 * Configuración de la IA (vacty.ai.*, desde las variables AI_*). La API key solo vive aquí y en el cliente del
 * proveedor: no se registra en logs ni se devuelve en ningún endpoint.
 *
 * @param budgetUsd         tope de gasto por mes calendario (UTC) en dólares; 0 = sin tope
 * @param priceInputPerMTok precio por millón de tokens de entrada del modelo configurado
 * @param priceOutputPerMTok precio por millón de tokens de salida (incluye el razonamiento)
 */
public record AiProperties(String provider, String apiKey, String model, Duration timeout, int maxRetries,
                           int maxRequestsPerUserHour, boolean refusalFallback, double budgetUsd,
                           double priceInputPerMTok, double priceOutputPerMTok) {
    public static final String ANTHROPIC = "anthropic";

    public boolean enabled() {
        return ANTHROPIC.equalsIgnoreCase(provider) && apiKey != null && !apiKey.isBlank();
    }

    /** Por qué la IA está apagada (null si está activa). */
    public String disabledReason() {
        if (!ANTHROPIC.equalsIgnoreCase(provider)) return "AI_PROVIDER=" + provider + ": la IA está desactivada.";
        if (apiKey == null || apiKey.isBlank()) return "Falta AI_API_KEY en el servidor.";
        return null;
    }

    /** Costo estimado en dólares de una cantidad de tokens con los precios configurados. */
    public double costUsd(long inputTokens, long outputTokens) {
        return inputTokens * priceInputPerMTok / 1_000_000.0 + outputTokens * priceOutputPerMTok / 1_000_000.0;
    }

    @Override
    public String toString() {
        // Nunca imprimir la clave
        return "AiProperties[provider=" + provider + ", model=" + model + ", timeout=" + timeout
                + ", maxRetries=" + maxRetries + ", budgetUsd=" + budgetUsd
                + ", apiKey=" + (apiKey == null || apiKey.isBlank() ? "<vacía>" : "<configurada>") + "]";
    }
}
