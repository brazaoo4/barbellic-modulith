package com.barbellic.coach;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.config.CoachAiProperties;
import com.barbellic.coach.internal.llm.ActiveLlmConfig;
import com.barbellic.coach.internal.llm.LlmClientConfigurationException;
import com.barbellic.coach.internal.llm.LlmInvocationException;
import com.barbellic.coach.internal.llm.SpringAiCoachingAdapter;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpringAiCoachingAdapterTest {

    private HttpServer server;
    private String baseUrl;
    private SpringAiCoachingAdapter adapter;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";

        // maxRetries=0 prevents SDK backoff delays when asserting HTTP error behavior in unit tests
        var props = new CoachAiProperties(
            AiProviderType.PROMPT_PACK_ONLY, null, null, 5, 0, 700, 0.3, null, null, null, null
        );
        adapter = new SpringAiCoachingAdapter(props);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("generateCoachingAnalysis: sends Bearer auth and parses Spring AI ChatClient response")
    void generate_validCompletion_parsesAssistantContent() {
        AtomicReference<String> authHeader = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();

        server.createContext("/v1/chat/completions", exchange -> {
            authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] payload = """
                {
                  "id": "chatcmpl-123",
                  "object": "chat.completion",
                  "created": 1700000000,
                  "model": "llama-3.3-70b-versatile",
                  "choices": [
                    {
                      "index": 0,
                      "message": {
                        "role": "assistant",
                        "content": "**Session Verdict**\\nSolid squat progression."
                      },
                      "finish_reason": "stop"
                    }
                  ]
                }
                """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });

        var config = new ActiveLlmConfig(AiProviderType.GROQ, baseUrl, "llama-3.3-70b-versatile", "gsk_secret_123");
        String result = adapter.generateCoachingAnalysis(config, "sys instructions", "workout context");

        assertThat(result).isEqualTo("**Session Verdict**\nSolid squat progression.");
        assertThat(authHeader.get()).isEqualTo("Bearer gsk_secret_123");
        assertThat(requestBody.get()).contains("llama-3.3-70b-versatile").contains("workout context");
    }

    @Test
    @DisplayName("generateCoachingAnalysis: automatically switches client when Admin updates model or key")
    void generate_configUpdated_rebuildsChatClientWithoutRestart() {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> latestBody = new AtomicReference<>();

        server.createContext("/v1/chat/completions", exchange -> {
            int n = calls.incrementAndGet();
            latestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] payload = ("""
                {
                  "id": "chatcmpl-%d",
                  "object": "chat.completion",
                  "created": 1700000000,
                  "model": "test-model",
                  "choices": [{"index": 0, "message": {"role": "assistant", "content": "Response %d"}, "finish_reason": "stop"}]
                }
                """.formatted(n, n)).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });

        String first = adapter.generateCoachingAnalysis(
            new ActiveLlmConfig(AiProviderType.OLLAMA, baseUrl, "llama3.2", null), "sys", "usr1"
        );
        adapter.invalidateCache();
        String second = adapter.generateCoachingAnalysis(
            new ActiveLlmConfig(AiProviderType.OPENAI, baseUrl, "gpt-4o-mini", "sk-new-key"), "sys", "usr2"
        );

        assertThat(first).isEqualTo("Response 1");
        assertThat(second).isEqualTo("Response 2");
        assertThat(latestBody.get()).contains("gpt-4o-mini");
    }

    @Test
    @DisplayName("generateCoachingAnalysis: maps 401 to non-retryable LlmClientConfigurationException without leaking key")
    void generate_unauthorized_throwsNonRetryableExceptionWithoutSecretLeak() {
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] payload = "{\"error\":{\"message\":\"Invalid API key\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(401, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });

        var config = new ActiveLlmConfig(AiProviderType.OPENAI, baseUrl, "gpt-4o-mini", "sk-super-secret-value");

        assertThatThrownBy(() -> adapter.generateCoachingAnalysis(config, "sys", "usr"))
            .isInstanceOf(LlmClientConfigurationException.class)
            .satisfies(ex -> {
                assertThat(((LlmClientConfigurationException) ex).isRetryable()).isFalse();
                assertThat(ex.getMessage()).doesNotContain("sk-super-secret-value");
            });
    }

    @Test
    @DisplayName("generateCoachingAnalysis: maps 503 to retryable LlmInvocationException")
    void generate_serverUnavailable_throwsRetryableException() {
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] payload = "{\"error\":{\"message\":\"Upstream overloaded\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(503, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });

        var config = new ActiveLlmConfig(AiProviderType.OPENAI, baseUrl, "gpt-4o-mini", "sk-key");

        assertThatThrownBy(() -> adapter.generateCoachingAnalysis(config, "sys", "usr"))
            .isInstanceOf(LlmInvocationException.class)
            .satisfies(ex -> assertThat(((LlmInvocationException) ex).isRetryable()).isTrue());
    }
}
