package com.barbellic.ingestion;

import com.barbellic.ingestion.event.SetType;
import com.barbellic.ingestion.internal.client.*;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.service.HevyReauthRequiredException;
import com.barbellic.ingestion.internal.service.HevyTokenService;
import com.barbellic.ingestion.internal.service.HevyUpstreamUnavailableException;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    @DisplayName("fetchWorkouts (Pro API): normalizes Pro API response into canonical HevyWorkoutsResponse")
    void fetchWorkouts_proApiKey_shouldNormalizeProResponse() {
        String proKey = "hevy_pro_api_key_123";

        var set = new HevyProWorkoutsResponse.ProSet(0, "normal", 100.0, 5, 8.5, null, null);
        var exercise = new HevyProWorkoutsResponse.ProExercise(0, "Overhead Press", "temp_ohp", List.of(set));
        var proWorkout = new HevyProWorkoutsResponse.ProWorkout(
            "pro_w1",
            "Shoulder Day",
            "2026-10-25T14:30:00Z",
            "2026-10-25T15:30:00Z",
            "2026-10-25T15:35:00Z",
            List.of(exercise)
        );
        var proResponse = new HevyProWorkoutsResponse(1, 1, List.of(proWorkout));
        when(hevyApiClient.getWorkoutsPro(proKey, "2026-10-20T00:00:00Z", 1, 10))
            .thenReturn(proResponse);

        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(userId, proKey, AuthType.PRO_API_KEY, "2026-10-20T00:00:00Z");

        assertThat(response.workouts()).hasSize(1);
        var normalized = response.workouts().getFirst();
        assertThat(normalized.id()).isEqualTo("pro_w1");
        assertThat(normalized.title()).isEqualTo("Shoulder Day");
        assertThat(normalized.startTime()).isEqualTo("2026-10-25T14:30:00Z");
        assertThat(normalized.endTime()).isEqualTo("2026-10-25T15:30:00Z");
        assertThat(normalized.sets()).hasSize(1);
        assertThat(normalized.sets().getFirst().exerciseTitle()).isEqualTo("Overhead Press");
        assertThat(normalized.sets().getFirst().weightKg()).isEqualTo(100.0);
        assertThat(normalized.sets().getFirst().reps()).isEqualTo(5);
        assertThat(normalized.sets().getFirst().rpe()).isEqualTo(8.5);

        verify(hevyApiClient).getWorkoutsPro(proKey, "2026-10-20T00:00:00Z", 1, 10);
    }

    @Test
    @DisplayName("Jackson deserialization: ensures Hevy PRO API JSON is parsed with snake_case and nested exercises")
    void jacksonDeserialization_proPayload_shouldParseCorrectly() throws Exception {
        String proJson = """
            {
              "page": 1,
              "page_count": 1,
              "workouts": [
                {
                  "id": "pro_w_99",
                  "title": "Pull Day",
                  "start_time": "2026-10-31T09:00:00Z",
                  "end_time": "2026-10-31T10:15:00Z",
                  "updated_at": "2026-10-31T10:20:00Z",
                  "exercises": [
                    {
                      "index": 0,
                      "title": "Deadlift",
                      "exercise_template_id": "temp_dl",
                      "sets": [
                        {
                          "index": 0,
                          "type": "normal",
                          "weight_kg": 180.0,
                          "reps": 3,
                          "rpe": 9.5,
                          "distance_meters": null,
                          "duration_seconds": null
                        }
                      ]
                    }
                  ]
                }
              ]
            }
            """;
        var mapper = new tools.jackson.databind.ObjectMapper();
        var response = mapper.readValue(proJson, HevyProWorkoutsResponse.class);
        assertThat(response.pageCount()).isEqualTo(1);
        assertThat(response.workouts()).hasSize(1);

        var workout = response.workouts().getFirst();
        assertThat(workout.id()).isEqualTo("pro_w_99");
        assertThat(workout.title()).isEqualTo("Pull Day");
        assertThat(workout.startTime()).isEqualTo("2026-10-31T09:00:00Z");
        assertThat(workout.endTime()).isEqualTo("2026-10-31T10:15:00Z");
        assertThat(workout.exercises()).hasSize(1);

        var ex = workout.exercises().getFirst();
        assertThat(ex.title()).isEqualTo("Deadlift");
        assertThat(ex.exerciseTemplateId()).isEqualTo("temp_dl");
        assertThat(ex.sets()).hasSize(1);

        var set = ex.sets().getFirst();
        assertThat(set.weightKg()).isEqualTo(180.0);
        assertThat(set.reps()).isEqualTo(3);
        assertThat(set.rpe()).isEqualTo(9.5);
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

    @Test
    @DisplayName("fetchWorkouts (OAuth): advances offset by actual Hevy 5-per-page count to pull full workout history")
    void fetchWorkouts_oauth_paginatesFivePerPageUntilEndOfHistory() {
        String token = "valid_web_token";
        String authHeader = "Bearer " + token;

        when(hevyApiClient.getAccountWeb(authHeader, "shelobs_hevy_web"))
            .thenReturn(new HevyWebAccountResponse("hevy_u1", "athlete_zero", "athlete@test.com"));

        List<HevyWebWorkoutsResponse.HevyWebWorkout> page0 = java.util.stream.IntStream.range(0, 5)
            .mapToObj(i -> new HevyWebWorkoutsResponse.HevyWebWorkout("w_" + i, "Push #" + i, 1793310000L - i * 86400L, null, List.of()))
            .toList();
        List<HevyWebWorkoutsResponse.HevyWebWorkout> page1 = java.util.stream.IntStream.range(5, 8)
            .mapToObj(i -> new HevyWebWorkoutsResponse.HevyWebWorkout("w_" + i, "Pull #" + i, 1793310000L - i * 86400L, null, List.of()))
            .toList();

        when(hevyApiClient.getWorkoutsWeb(authHeader, "shelobs_hevy_web", "athlete_zero", 0))
            .thenReturn(new HevyWebWorkoutsResponse(page0));
        when(hevyApiClient.getWorkoutsWeb(authHeader, "shelobs_hevy_web", "athlete_zero", 5))
            .thenReturn(new HevyWebWorkoutsResponse(page1));
        when(hevyApiClient.getWorkoutsWeb(authHeader, "shelobs_hevy_web", "athlete_zero", 8))
            .thenReturn(new HevyWebWorkoutsResponse(List.of()));

        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(userId, token, AuthType.OAUTH_CREDENTIALS, null);

        assertThat(response.workouts()).hasSize(8);
        assertThat(response.workouts()).extracting(HevyWorkoutsResponse.HevyWorkout::id)
            .containsExactly("w_0", "w_1", "w_2", "w_3", "w_4", "w_5", "w_6", "w_7");
    }

    @Test
    @DisplayName("SetType normalization: maps warmup, normal, failure, and dropset accurately")
    void setType_normalization_shouldMapAllTypesCorrectly() {
        assertThat(SetType.fromString("warmup")).isEqualTo(SetType.WARMUP);
        assertThat(SetType.fromString("warm_up")).isEqualTo(SetType.WARMUP);
        assertThat(SetType.fromString("normal")).isEqualTo(SetType.NORMAL);
        assertThat(SetType.fromString("failure")).isEqualTo(SetType.FAILURE);
        assertThat(SetType.fromString("dropset")).isEqualTo(SetType.DROPSET);
        assertThat(SetType.fromString("drop_set")).isEqualTo(SetType.DROPSET);
        assertThat(SetType.fromString("unknown_type")).isEqualTo(SetType.UNKNOWN);
        assertThat(SetType.fromString(null)).isEqualTo(SetType.NORMAL);
    }

    @Test
    @DisplayName("hevyFallback: rethrows HevyReauthRequiredException and throws HevyUpstreamUnavailableException otherwise")
    void hevyFallback_rethrowsReauthAndThrowsUpstreamUnavailable() {
        var reauth = new HevyReauthRequiredException("Session expired");
        assertThatThrownBy(() -> resilientHevyClient.hevyFallback(userId, "tok", AuthType.OAUTH_CREDENTIALS, null, reauth))
            .isSameAs(reauth);

        var upstream = new RuntimeException("502 Bad Gateway");
        assertThatThrownBy(() -> resilientHevyClient.hevyFallback(userId, "tok", AuthType.PRO_API_KEY, null, upstream))
            .isInstanceOf(HevyUpstreamUnavailableException.class)
            .hasCause(upstream);
    }
}
