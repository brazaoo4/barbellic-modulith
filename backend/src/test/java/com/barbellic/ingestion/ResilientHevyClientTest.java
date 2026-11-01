package com.barbellic.ingestion;

import com.barbellic.ingestion.internal.client.*;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.service.HevyTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.HttpClientErrorException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResilientHevyClientTest {

    @Mock
    private HevyApiClient hevyApiClient;

    @Mock
    private HevyTokenService hevyTokenService;

    private ResilientHevyClient resilientHevyClient;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        resilientHevyClient = new ResilientHevyClient(hevyApiClient, hevyTokenService);
    }

    @Test
    @DisplayName("fetchWorkouts (OAuth): successfully normalizes Hevy Web response into canonical HevyWorkoutsResponse")
    void fetchWorkouts_oauth_shouldNormalizeWebResponse() {
        String token = "valid_web_token";
        String authHeader = "Bearer " + token;

        when(hevyApiClient.getAccountWeb(authHeader, "shelobs_hevy_web"))
            .thenReturn(new HevyWebAccountResponse("hevy_u1", "athlete_zero", "athlete@test.com"));

        var set1 = new HevyWebWorkoutsResponse.HevyWebSet(0, 80.0, 10, 8.5);
        var exercise1 = new HevyWebWorkoutsResponse.HevyWebExercise("ex_1", "Bench Press", List.of(set1));
        var webWorkout = new HevyWebWorkoutsResponse.HevyWebWorkout(
            "w_1",
            "Chest Day",
            1793309560L,
            1793312468L,
            List.of(exercise1)
        );

        when(hevyApiClient.getWorkoutsWeb(authHeader, "shelobs_hevy_web", "athlete_zero", 0))
            .thenReturn(new HevyWebWorkoutsResponse(List.of(webWorkout)));

        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(userId, token, AuthType.OAUTH_CREDENTIALS, null);

        assertThat(response.workouts()).hasSize(1);
        HevyWorkoutsResponse.HevyWorkout workout = response.workouts().getFirst();
        assertThat(workout.id()).isEqualTo("w_1");
        assertThat(workout.title()).isEqualTo("Chest Day");
        assertThat(workout.startTime()).isEqualTo("2026-10-29T21:32:40Z");
        assertThat(workout.endTime()).isEqualTo("2026-10-29T22:21:08Z");
        assertThat(workout.sets()).hasSize(1);

        HevyWorkoutsResponse.HevySet set = workout.sets().getFirst();
        assertThat(set.exerciseTitle()).isEqualTo("Bench Press");
        assertThat(set.weightKg()).isEqualTo(80.0);
        assertThat(set.reps()).isEqualTo(10);
        assertThat(set.rpe()).isEqualTo(8.5);
    }

    @Test
    @DisplayName("fetchWorkouts (OAuth): auto-refreshes token and retries when AccessTokenExpired is returned")
    void fetchWorkouts_whenAccessTokenExpired_shouldRefreshAndRetry() {
        String expiredToken = "expired_token";
        String freshToken = "fresh_token";

        String expiredBody = "{\"error\":\"AccessTokenExpired\"}";
        HttpClientErrorException unauthorized = HttpClientErrorException.create(
            HttpStatusCode.valueOf(401),
            "Unauthorized",
            HttpHeaders.EMPTY,
            expiredBody.getBytes(StandardCharsets.UTF_8),
            StandardCharsets.UTF_8
        );

        // First call with expired token throws 401 AccessTokenExpired
        when(hevyApiClient.getAccountWeb("Bearer " + expiredToken, "shelobs_hevy_web"))
            .thenThrow(unauthorized);

        // Token service returns new token
        when(hevyTokenService.refreshUserToken(userId)).thenReturn(freshToken);

        // Retry with fresh token succeeds
        when(hevyApiClient.getAccountWeb("Bearer " + freshToken, "shelobs_hevy_web"))
            .thenReturn(new HevyWebAccountResponse("hevy_u1", "athlete_zero", "athlete@test.com"));
        when(hevyApiClient.getWorkoutsWeb("Bearer " + freshToken, "shelobs_hevy_web", "athlete_zero", 0))
            .thenReturn(new HevyWebWorkoutsResponse(List.of()));

        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(userId, expiredToken, AuthType.OAUTH_CREDENTIALS, null);

        assertThat(response).isNotNull();
        verify(hevyTokenService).refreshUserToken(userId);
    }

    @Test
    @DisplayName("fetchWorkouts (OAuth): returns empty response on 404 Not Found")
    void fetchWorkouts_when404NotFound_shouldReturnEmpty() {
        String token = "valid_token";
        String authHeader = "Bearer " + token;

        when(hevyApiClient.getAccountWeb(authHeader, "shelobs_hevy_web"))
            .thenReturn(new HevyWebAccountResponse("hevy_u1", "athlete_zero", "athlete@test.com"));

        when(hevyApiClient.getWorkoutsWeb(authHeader, "shelobs_hevy_web", "athlete_zero", 0))
            .thenThrow(HttpClientErrorException.create(HttpStatusCode.valueOf(404), "Not Found", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));

        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(userId, token, AuthType.OAUTH_CREDENTIALS, null);

        assertThat(response.workouts()).isEmpty();
    }

    @Test
    @DisplayName("fetchWorkouts (Pro API): delegates directly to getWorkoutsPro")
    void fetchWorkouts_proApiKey_shouldDelegateToGetWorkoutsPro() {
        String proKey = "hevy_pro_api_key_123";

        var expectedResponse = new HevyWorkoutsResponse(1, 1, List.of());
        when(hevyApiClient.getWorkoutsPro(proKey, "2026-10-20T00:00:00Z", 1, 20))
            .thenReturn(expectedResponse);

        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(userId, proKey, AuthType.PRO_API_KEY, "2026-10-20T00:00:00Z");

        assertThat(response).isEqualTo(expectedResponse);
        verify(hevyApiClient).getWorkoutsPro(proKey, "2026-10-20T00:00:00Z", 1, 20);
    }

    @Test
    @DisplayName("Jackson deserialization: ensures weight_kg is correctly parsed into HevyWebWorkoutsResponse")
    void jacksonDeserialization_shouldParseWeightKgCorrectly() throws Exception {
        String json = """
            {
              "workouts": [
                {
                  "id": "w_test",
                  "name": "Leg Day",
                  "start_time": 1793309560,
                  "exercises": [
                    {
                      "id": "ex_1",
                      "title": "Squat",
                      "sets": [
                        {
                          "index": 0,
                          "weight_kg": 120.5,
                          "reps": 5,
                          "rpe": 9.0
                        }
                      ]
                    }
                  ]
                }
              ]
            }
            """;
        var mapper = new tools.jackson.databind.ObjectMapper();
        var response = mapper.readValue(json, HevyWebWorkoutsResponse.class);
        assertThat(response.workouts()).hasSize(1);
        var set = response.workouts().getFirst().exercises().getFirst().sets().getFirst();
        assertThat(set.weightKg()).isEqualTo(120.5);
    }

    @Test
    @DisplayName("fetchWorkouts (OAuth): stops pagination and excludes workouts older than since parameter")
    void fetchWorkouts_oauth_withSinceTimestamp_shouldFilterOlderWorkouts() {
        String token = "valid_web_token";
        String authHeader = "Bearer " + token;

        when(hevyApiClient.getAccountWeb(authHeader, "shelobs_hevy_web"))
            .thenReturn(new HevyWebAccountResponse("hevy_u1", "athlete_zero", "athlete@test.com"));

        // Workout 1: epoch 1793310000 -> 2026-10-29T21:40:00Z (NEWER than since)
        var w1 = new HevyWebWorkoutsResponse.HevyWebWorkout("w_newer", "Newer Workout", 1793310000L, null, List.of());
        // Workout 2: epoch 1793300000 -> 2026-10-29T18:53:20Z (OLDER than since)
        var w2 = new HevyWebWorkoutsResponse.HevyWebWorkout("w_older", "Older Workout", 1793300000L, null, List.of());

        when(hevyApiClient.getWorkoutsWeb(authHeader, "shelobs_hevy_web", "athlete_zero", 0))
            .thenReturn(new HevyWebWorkoutsResponse(List.of(w1, w2)));

        String since = "2026-10-29T20:00:00Z";
        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(userId, token, AuthType.OAUTH_CREDENTIALS, since);

        assertThat(response.workouts()).hasSize(1);
        assertThat(response.workouts().getFirst().id()).isEqualTo("w_newer");
    }
}
