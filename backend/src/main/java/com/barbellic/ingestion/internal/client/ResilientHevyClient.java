package com.barbellic.ingestion.internal.client;

import com.barbellic.ingestion.event.SetType;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.service.HevyReauthRequiredException;
import com.barbellic.ingestion.internal.service.HevyTokenService;
import com.barbellic.ingestion.internal.service.HevyUpstreamUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import org.jspecify.annotations.Nullable;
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
    private static final int PAGE_SIZE = 10;
    private static final int MAX_PAGES = 10;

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
                return fetchWebWorkouts(token, since);
            } catch (HttpClientErrorException.Unauthorized e) {
                // Check if it's token expiration
                if (e.getResponseBodyAsString().contains("AccessTokenExpired")) {
                    log.info("Access token expired for user {}. Initiating token refresh...", userId);
                    String newToken = hevyTokenService.refreshUserToken(userId);
                    // Retry once with the fresh token
                    return fetchWebWorkouts(newToken, since);
                }
                throw e;
            }
        }
        return fetchProWorkouts(token, since);
    }

    private HevyWorkoutsResponse fetchWebWorkouts(String token, @Nullable String since) {
        String authHeader = "Bearer " + token;
        Instant sinceInstant = (since != null && !since.isBlank()) ? Instant.parse(since) : null;

        // 1. Resolve username
        HevyWebAccountResponse account = hevyApiClient.getAccountWeb(authHeader, WEB_API_KEY);
        if (account == null || account.username() == null) {
            log.warn("Failed to retrieve username from Hevy Web API");
            return HevyWorkoutsResponse.empty();
        }

        // 2. Paginate through workouts until we reach 'sinceInstant' or end of history
        List<HevyWorkoutsResponse.HevyWorkout> normalized = new ArrayList<>();
        for (int page = 0; page < MAX_PAGES; page++) {
            int offset = page * PAGE_SIZE;
            HevyWebWorkoutsResponse webResponse;
            try {
                webResponse = hevyApiClient.getWorkoutsWeb(authHeader, WEB_API_KEY, account.username(), offset);
            } catch (HttpClientErrorException.NotFound e) {
                break; // Hevy returns 404 when offset is past the end
            }

            if (webResponse == null || webResponse.workouts() == null || webResponse.workouts().isEmpty()) {
                break;
            }

            boolean reachedOldWorkouts = false;
            for (var w : webResponse.workouts()) {
                Instant workoutStart = w.startTime() != null
                    ? Instant.ofEpochSecond(w.startTime())
                    : Instant.now();

                if (sinceInstant != null && !workoutStart.isAfter(sinceInstant)) {
                    reachedOldWorkouts = true;
                    break;
                }

                List<HevyWorkoutsResponse.HevySet> sets = normalizeSets(w);
                String endTimeStr = w.endTime() != null
                    ? Instant.ofEpochSecond(w.endTime()).toString()
                    : null;

                normalized.add(new HevyWorkoutsResponse.HevyWorkout(
                    w.id(),
                    w.name() != null ? w.name() : "Workout",
                    workoutStart.toString(),
                    endTimeStr,
                    sets
                ));
            }

            if (reachedOldWorkouts || webResponse.workouts().size() < PAGE_SIZE) {
                break;
            }
        }
        return new HevyWorkoutsResponse(1, 1, normalized);
    }

    private HevyWorkoutsResponse fetchProWorkouts(String token, @Nullable String since) {
        Instant sinceInstant = (since != null && !since.isBlank()) ? Instant.parse(since) : null;
        List<HevyWorkoutsResponse.HevyWorkout> normalized = new ArrayList<>();
        int page = 1;
        int pageCount = 1;

        while (page <= pageCount && page <= MAX_PAGES) {
            HevyProWorkoutsResponse proResponse;
            try {
                proResponse = hevyApiClient.getWorkoutsPro(token, since, page, PAGE_SIZE);
            } catch (HttpClientErrorException.NotFound e) {
                break; // Hevy returns 404 when offset/page is past the end
            }

            if (proResponse == null || proResponse.workouts() == null || proResponse.workouts().isEmpty()) {
                break;
            }

            pageCount = proResponse.pageCount();
            boolean reachedOldWorkouts = false;

            for (var w : proResponse.workouts()) {
                Instant workoutStart = parseInstant(w.startTime());

                if (sinceInstant != null && !workoutStart.isAfter(sinceInstant)) {
                    reachedOldWorkouts = true;
                    break;
                }

                List<HevyWorkoutsResponse.HevySet> sets = normalizeProSets(w);
                String endTimeStr = w.endTime() != null ? parseInstant(w.endTime()).toString() : null;

                normalized.add(new HevyWorkoutsResponse.HevyWorkout(
                    w.id(),
                    w.title() != null ? w.title() : "Workout",
                    workoutStart.toString(),
                    endTimeStr,
                    sets
                ));
            }

            if (reachedOldWorkouts || proResponse.workouts().size() < PAGE_SIZE) {
                break;
            }

            page++;
        }
        return new HevyWorkoutsResponse(1, 1, normalized);
    }

    private List<HevyWorkoutsResponse.HevySet> normalizeSets(HevyWebWorkoutsResponse.HevyWebWorkout w) {
        List<HevyWorkoutsResponse.HevySet> sets = new ArrayList<>();
        if (w.exercises() != null) {
            for (int eIdx = 0; eIdx < w.exercises().size(); eIdx++) {
                var e = w.exercises().get(eIdx);
                int exerciseIndex = e.index() != null ? e.index() : eIdx;
                String templateId = e.exerciseTemplateId() != null ? e.exerciseTemplateId() : e.templateId();
                if (e.sets() != null) {
                    for (var s : e.sets()) {
                        String rawType = s.setType() != null ? s.setType()
                            : s.indicator() != null ? s.indicator()
                            : s.type();
                        SetType setType = SetType.fromString(rawType);
                        sets.add(new HevyWorkoutsResponse.HevySet(
                            exerciseIndex,
                            e.title() != null ? e.title() : "Unknown Exercise",
                            templateId,
                            s.index(),
                            setType,
                            s.weightKg(),
                            s.reps(),
                            s.rpe(),
                            s.durationSeconds(),
                            s.distanceMeters()
                        ));
                    }
                }
            }
        }
        return sets;
    }

    private List<HevyWorkoutsResponse.HevySet> normalizeProSets(HevyProWorkoutsResponse.ProWorkout w) {
        List<HevyWorkoutsResponse.HevySet> sets = new ArrayList<>();
        if (w.exercises() != null) {
            for (int eIdx = 0; eIdx < w.exercises().size(); eIdx++) {
                var exercise = w.exercises().get(eIdx);
                int exerciseIndex = exercise.index() != 0 ? exercise.index() : eIdx;
                if (exercise.sets() != null) {
                    for (var s : exercise.sets()) {
                        SetType setType = SetType.fromString(s.type());
                        sets.add(new HevyWorkoutsResponse.HevySet(
                            exerciseIndex,
                            exercise.title() != null ? exercise.title() : "Unknown Exercise",
                            exercise.exerciseTemplateId(),
                            s.index(),
                            setType,
                            s.weightKg(),
                            s.reps(),
                            s.rpe(),
                            s.durationSeconds(),
                            s.distanceMeters()
                        ));
                    }
                }
            }
        }
        return sets;
    }

    private Instant parseInstant(@Nullable String timeStr) {
        if (timeStr == null || timeStr.isBlank()) {
            return Instant.now();
        }
        try {
            return Instant.parse(timeStr);
        } catch (Exception e) {
            try {
                return Instant.ofEpochSecond(Long.parseLong(timeStr));
            } catch (Exception ex) {
                return Instant.now();
            }
        }
    }

    public HevyWorkoutsResponse hevyFallback(UUID userId, String token, AuthType authType, String since, Throwable ex) {
        if (ex instanceof HevyReauthRequiredException reauthEx) {
            throw reauthEx;
        }
        log.warn("Hevy API call fallback triggered for user {}: {}", userId, ex.getMessage());
        throw new HevyUpstreamUnavailableException("Hevy upstream API is currently unavailable", ex);
    }
}
