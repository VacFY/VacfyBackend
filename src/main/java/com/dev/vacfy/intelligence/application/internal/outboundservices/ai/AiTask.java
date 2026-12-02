package com.dev.vacfy.intelligence.application.internal.outboundservices.ai;

/**
 * Tareas generativas de VacTy Intelligence. Cada una tiene su prompt y su esquema JSON versionados en
 * resources/intelligence/prompts/{name}.v{version}.md y .schema.json.
 *
 * @param effort    low | medium (profundidad de razonamiento del modelo)
 * @param maxTokens tope de tokens de salida (incluye el razonamiento)
 */
public enum AiTask {
    PREDICT_EXPLAIN("predict-explain", 1, "low", 4000),
    INCIDENT_QUESTIONS("incident-questions", 1, "low", 4000),
    INCIDENT_ANALYSIS("incident-analysis", 1, "medium", 8000),
    REPORT_NARRATIVE("report-narrative", 1, "low", 8000);

    private final String promptName;
    private final int version;
    private final String effort;
    private final int maxTokens;

    AiTask(String promptName, int version, String effort, int maxTokens) {
        this.promptName = promptName;
        this.version = version;
        this.effort = effort;
        this.maxTokens = maxTokens;
    }

    public String promptName() {
        return promptName;
    }

    public int version() {
        return version;
    }

    public String effort() {
        return effort;
    }

    public int maxTokens() {
        return maxTokens;
    }

    /** "predict-explain@v1": se guarda en la auditoría y en cada salida. */
    public String promptVersion() {
        return promptName + "@v" + version;
    }
}
