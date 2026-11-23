package com.barbellic.coach.internal.llm;

import com.barbellic.coach.event.AiProviderType;
import org.jspecify.annotations.Nullable;

public record ActiveLlmConfig(
    AiProviderType provider,
    String baseUrl,
    String model,
    @Nullable String apiKey
) {
}
