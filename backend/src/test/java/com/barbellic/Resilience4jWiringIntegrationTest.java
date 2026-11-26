package com.barbellic;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.llm.ActiveLlmConfig;
import com.barbellic.coach.internal.llm.SpringAiCoachingAdapter;
import com.barbellic.ingestion.internal.client.ResilientHevyClient;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.service.HevyUpstreamUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class Resilience4jWiringIntegrationTest {

    @Autowired
    private ResilientHevyClient resilientHevyClient;

    @Autowired
    private SpringAiCoachingAdapter springAiCoachingAdapter;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private RateLimiterRegistry rateLimiterRegistry;

    @Test
    @DisplayName("Resilience4j AOP proxies and configured instances activate cleanly on Spring Boot 4.2.0")
    void resilience4jAopProxiesAndConfig_areActiveOnBoot42() {
        assertThat(AopUtils.isAopProxy(resilientHevyClient)).isTrue();
        assertThat(AopUtils.isAopProxy(springAiCoachingAdapter)).isTrue();

        CircuitBreaker hevyCb = circuitBreakerRegistry.circuitBreaker("hevyApi");
        assertThat(hevyCb.getCircuitBreakerConfig().getFailureRateThreshold()).isEqualTo(50.0f);
        assertThat(hevyCb.getCircuitBreakerConfig().getSlidingWindowSize()).isEqualTo(10);

        CircuitBreaker llmCb = circuitBreakerRegistry.circuitBreaker("llmApi");
        assertThat(llmCb.getCircuitBreakerConfig().getFailureRateThreshold()).isEqualTo(50.0f);
        assertThat(llmCb.getCircuitBreakerConfig().getSlidingWindowSize()).isEqualTo(10);

        RateLimiter hevyRl = rateLimiterRegistry.rateLimiter("hevyApi");
        assertThat(hevyRl.getRateLimiterConfig().getLimitForPeriod()).isEqualTo(30);
    }

    @Test
    @DisplayName("Open circuit breakers trigger ResilientHevyClient fallback and reject LLM calls via AOP proxy")
    void openCircuitBreakers_triggerHevyFallbackAndLlmCallNotPermitted() {
        CircuitBreaker hevyCb = circuitBreakerRegistry.circuitBreaker("hevyApi");
        hevyCb.transitionToOpenState();
        try {
            assertThatThrownBy(() -> resilientHevyClient.fetchWorkouts(
                UUID.randomUUID(),
                "test-token",
                AuthType.PRO_API_KEY,
                null
            ))
                .isInstanceOf(HevyUpstreamUnavailableException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        } finally {
            hevyCb.reset();
        }

        CircuitBreaker llmCb = circuitBreakerRegistry.circuitBreaker("llmApi");
        llmCb.transitionToOpenState();
        try {
            var config = new ActiveLlmConfig(
                AiProviderType.OPENAI,
                "https://api.openai.com/v1",
                "gpt-4o-mini",
                "sk-test"
            );
            assertThatThrownBy(() -> springAiCoachingAdapter.generateCoachingAnalysis(config, "sys", "usr"))
                .isInstanceOf(CallNotPermittedException.class);
        } finally {
            llmCb.reset();
        }
    }
}
