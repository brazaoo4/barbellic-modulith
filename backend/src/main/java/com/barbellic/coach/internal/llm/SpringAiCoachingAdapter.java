package com.barbellic.coach.internal.llm;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.config.CoachAiProperties;
import com.openai.errors.OpenAIException;
import com.openai.errors.OpenAIServiceException;
import com.openai.errors.RateLimitException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

@Component
public class SpringAiCoachingAdapter implements LlmProviderPort {

    private final CoachAiProperties properties;
    private final AtomicReference<@Nullable CachedChatClient> cachedClient = new AtomicReference<>();

    private record CachedChatClient(String configFingerprint, ChatClient chatClient) {
    }
    public SpringAiCoachingAdapter(CoachAiProperties properties) {
        this.properties = properties;
    }

    @Override
    @CircuitBreaker(name = "llmApi")
    public String generateCoachingAnalysis(
        ActiveLlmConfig config,
        String systemPrompt,
        String userPrompt
    ) {
        ChatClient chatClient = getOrCreateChatClient(config);
        return executePromptCall(config, () -> chatClient.prompt()
            .system(systemPrompt)
            .user(userPrompt)
            .call()
            .content());
    }

    @Override
    @CircuitBreaker(name = "llmApi")
    public String generateChatReply(
        ActiveLlmConfig config,
        String systemPrompt,
        List<ChatTurn> turns
    ) {
        ChatClient chatClient = getOrCreateChatClient(config);
        List<Message> messages = turns.stream()
            .<Message>map(turn -> "assistant".equalsIgnoreCase(turn.role())
                ? new AssistantMessage(turn.content())
                : new UserMessage(turn.content()))
            .toList();

        return executePromptCall(config, () -> chatClient.prompt()
            .system(systemPrompt)
            .messages(messages)
            .call()
            .content());
    }

    private static String executePromptCall(ActiveLlmConfig config, Supplier<@Nullable String> call) {
        try {
            String content = call.get();
            if (content == null || content.isBlank()) {
                throw new LlmInvocationException("Blank completion content from " + config.provider(), true);
            }
            return content.trim();
        } catch (RateLimitException ex) {
            throw new LlmInvocationException("Rate limited by " + config.provider() + " (HTTP 429)", true, ex);
        } catch (OpenAIServiceException ex) {
            int code = ex.statusCode();
            if (code >= 400 && code < 500 && code != 429) {
                throw new LlmClientConfigurationException(
                    "LLM provider " + config.provider() + " rejected configuration or credentials (HTTP " + code + ")",
                    ex
                );
            }
            throw new LlmInvocationException(
                "LLM provider " + config.provider() + " returned HTTP " + code,
                true,
                ex
            );
        } catch (OpenAIException ex) {
            throw new LlmInvocationException("Transport or SDK error calling " + config.provider(), true, ex);
        }
    }

    @Override
    public void invalidateCache() {
        cachedClient.set(null);
    }

    private ChatClient getOrCreateChatClient(ActiveLlmConfig config) {
        String fingerprint = fingerprint(config);
        CachedChatClient current = cachedClient.get();
        if (current != null && current.configFingerprint().equals(fingerprint)) {
            return current.chatClient();
        }

        // Non-null apiKey avoids OpenAiSetup.detectApiKey() falling back to host OPENAI_API_KEY env var on Ollama.
        String effectiveKey = (config.apiKey() != null && !config.apiKey().isBlank())
            ? config.apiKey()
            : "ollama";

        OpenAiChatOptions.Builder optionsBuilder = OpenAiChatOptions.builder()
            .baseUrl(config.baseUrl())
            .apiKey(effectiveKey)
            .model(config.model())
            .temperature(properties.temperature())
            .maxTokens(properties.maxResponseTokens())
            .timeout(Duration.ofSeconds(properties.readTimeoutSeconds()))
            .maxRetries(properties.maxRetries());

        if (config.provider() == AiProviderType.GEMINI) {
            // Keep thinking overhead bounded so visible Markdown coaching text isn't truncated.
            optionsBuilder.reasoningEffort("low");
        }

        OpenAiChatOptions options = optionsBuilder.build();

        // When openAiClient is omitted, OpenAiChatModel.builder().build() invokes OpenAiSetup.setupSyncClient(...)
        // using Spring AI's built-in SpringAiOpenAiHttpClient.
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
            .options(options)
            .build();

        ChatClient rebuilt = ChatClient.create(chatModel);
        cachedClient.set(new CachedChatClient(fingerprint, rebuilt));
        return rebuilt;
    }

    private static String fingerprint(ActiveLlmConfig config) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String raw = config.provider().name()
                + "|" + config.baseUrl()
                + "|" + config.model()
                + "|" + (config.apiKey() != null ? config.apiKey() : "");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
