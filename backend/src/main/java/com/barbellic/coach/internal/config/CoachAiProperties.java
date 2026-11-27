package com.barbellic.coach.internal.config;

import com.barbellic.coach.event.AiProviderType;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Objects;

@ConfigurationProperties(prefix = "barbellic.coach")
public record CoachAiProperties(
    @Nullable AiProviderType provider,
    @Nullable String model,
    @Nullable String apiKey,
    int readTimeoutSeconds,
    int maxRetries,
    int maxResponseTokens,
    double temperature,
    ProviderEndpoint ollama,
    ProviderEndpoint groq,
    ProviderEndpoint openai,
    ProviderEndpoint gemini
) {
    public record ProviderEndpoint(String baseUrl, String defaultModel) {
    }

    public CoachAiProperties {
        provider = provider != null ? provider : AiProviderType.PROMPT_PACK_ONLY;
        readTimeoutSeconds = readTimeoutSeconds > 0 ? readTimeoutSeconds : 45;
        maxRetries = maxRetries >= 0 ? maxRetries : 2;
        maxResponseTokens = maxResponseTokens > 0 ? maxResponseTokens : 4096;
        temperature = temperature >= 0.0 && temperature <= 2.0 ? temperature : 0.3;
        ollama = Objects.requireNonNullElse(ollama, new ProviderEndpoint("http://localhost:11434/v1", "llama3.2"));
        groq = Objects.requireNonNullElse(groq, new ProviderEndpoint("https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"));
        openai = Objects.requireNonNullElse(openai, new ProviderEndpoint("https://api.openai.com/v1", "gpt-4o-mini"));
        gemini = Objects.requireNonNullElse(gemini, new ProviderEndpoint("https://generativelanguage.googleapis.com/v1beta/openai/", "gemini-3.5-flash-lite"));
    }

    public AiProviderType effectiveProvider() {
        return provider != null ? provider : AiProviderType.PROMPT_PACK_ONLY;
    }
}
