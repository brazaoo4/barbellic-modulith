package com.barbellic.coach.internal.llm;

public interface LlmProviderPort {

    String generateCoachingAnalysis(ActiveLlmConfig config, String systemPrompt, String userPrompt);

    default void invalidateCache() {
    }
}
