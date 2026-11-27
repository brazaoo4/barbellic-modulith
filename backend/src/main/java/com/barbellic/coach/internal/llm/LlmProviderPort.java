package com.barbellic.coach.internal.llm;

import java.util.List;

public interface LlmProviderPort {

    record ChatTurn(String role, String content) {}

    String generateCoachingAnalysis(ActiveLlmConfig config, String systemPrompt, String userPrompt);

    String generateChatReply(ActiveLlmConfig config, String systemPrompt, List<ChatTurn> turns);

    default void invalidateCache() {
    }
}
