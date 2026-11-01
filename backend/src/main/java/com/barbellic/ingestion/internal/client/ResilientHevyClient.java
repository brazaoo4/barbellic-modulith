package com.barbellic.ingestion.internal.client;

import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.service.HevyTokenService;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class ResilientHevyClient {

    private static final Logger log = LoggerFactory.getLogger(ResilientHevyClient.class);
    private static final String WEB_API_KEY = "shelobs_hevy_web";

    private final HevyApiClient hevyApiClient;
    private final HevyTokenService hevyTokenService;

    public ResilientHevyClient(
        HevyApiClient hevyApiClient,
        HevyTokenService hevyTokenService
    ) {
        this.hevyApiClient = hevyApiClient;
        this.hevyTokenService = hevyTokenService;
    }

    @CircuitBreaker(name = "hevyApi", fallbackMethod = "hevyFallback")
    @RateLimiter(name = "hevyApi")
    public HevyWorkoutsResponse fetchWorkouts(UUID userId, String token, AuthType authType, String since) {
        if (authType == AuthType.OAUTH_CREDENTIALS) {
            try {
                return fetchWebWorkouts(token);
            } catch (HttpClientErrorException.Unauthorized e) {
                // Check if it's token expiration
                if (e.getResponseBodyAsString().contains("AccessTokenExpired")) {
                    log.info("Access token expired for user {}. Initiating token refresh...", userId);
                    String newToken = hevyTokenService.refreshUserToken(userId);
                    // Retry once with the fresh token
                    return fetchWebWorkouts(newToken);
                }
                throw e;
            }
        }
        return hevyApiClient.getWorkoutsPro(token, since, 1, 20);
    }

    private HevyWorkoutsResponse fetchWebWorkouts(String token) {
        String authHeader = "Bearer " + token;

        // 1. Resolve username
        HevyWebAccountResponse account = hevyApiClient.getAccountWeb(authHeader, WEB_API_KEY);
        if (account == null || account.username() == null) {
            log.warn("Failed to retrieve username from Hevy Web API");
            return HevyWorkoutsResponse.empty();
        }

        // 2. Fetch workouts
        HevyWebWorkoutsResponse webResponse;
        try {
            webResponse = hevyApiClient.getWorkoutsWeb(authHeader, WEB_API_KEY, account.username(), 0);
        } catch (HttpClientErrorException.NotFound e) {
            // Hevy returns 404 if the user has 0 workouts
            return HevyWorkoutsResponse.empty();
        }

        if (webResponse == null || webResponse.workouts() == null) {
            return HevyWorkoutsResponse.empty();
        }

        // 3. Normalize into canonical HevyWorkoutResponse
        List<HevyWorkoutsResponse.HevyWorkout> normalized = new ArrayList<>();
        webResponse.workouts().forEach(w -> {
            List<HevyWorkoutsResponse.HevySet> sets = new ArrayList<>();
            if (w.exercises() != null) {
                w.exercises().forEach(e -> {
                    if (e.sets() != null) {
                        e.sets().forEach(s -> {
                            sets.add(new HevyWorkoutsResponse.HevySet(
                                e.title() != null ? e.title() : "Unknown Exercise",
                                s.index(),
                                s.weightKg() != null ? s.weightKg() : 0.0,
                                s.reps() != null ? s.reps() : 0,
                                s.rpe() != null ? s.rpe() : 0.0
                            ));
                        });
                    }
                });
            }
            String startTimeStr = w.startTime() != null
                ? Instant.ofEpochSecond(w.startTime()).toString()
                : Instant.now().toString();
            String endTimeStr = w.endTime() != null
                ? Instant.ofEpochSecond(w.endTime()).toString()
                : null;

            normalized.add(new HevyWorkoutsResponse.HevyWorkout(
                w.id(),
                w.name() != null ? w.name() : "Workout",
                startTimeStr,
                endTimeStr,
                sets
            ));
        });
        return new HevyWorkoutsResponse(1, 1, normalized);
    }

    public HevyWorkoutsResponse hevyFallback(UUID userId, String token, AuthType authType, String since, Throwable ex) {
        log.warn("Hevy API call fallback triggered for user {}: {}", userId, ex.getMessage());
        return HevyWorkoutsResponse.empty();
    }
}
