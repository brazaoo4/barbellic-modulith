package com.barbellic.ingestion;

import com.barbellic.ingestion.event.WorkoutSyncedEvent;
import com.barbellic.ingestion.internal.client.HevyWorkoutsResponse;
import com.barbellic.ingestion.internal.client.ResilientHevyClient;
import com.barbellic.ingestion.internal.domain.*;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.repository.HevyWorkoutSyncDataRepository;
import com.barbellic.ingestion.internal.service.HevySyncService;
import com.barbellic.ingestion.internal.service.HevyUpstreamUnavailableException;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HevySyncServiceTest {

    @Mock
    private HevyConnectionRepository connectionRepository;

    @Mock
    private HevyWorkoutSyncDataRepository syncDataRepository;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private AesGcmSecretEncryptor encryptor;

    @Mock
    private ResilientHevyClient resilientHevyClient;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private HevySyncService syncService;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        syncService = new HevySyncService(
            connectionRepository,
            syncDataRepository,
            redisTemplate,
            encryptor,
            resilientHevyClient,
            eventPublisher
        );
    }

    @Test
    @DisplayName("syncUserWorkouts: successfully fetches workouts, publishes events, and updates last_synced_at")
    void syncUserWorkouts_shouldFetchPublishAndStampTimestamp() throws Exception {
        HevyConnection connection = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "hevy_u1");
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:hevy:token:" + userId)).thenReturn("enc_access_token");
        when(encryptor.decrypt("enc_access_token")).thenReturn("plain_access_token");

        var set1 = new HevyWorkoutsResponse.HevySet("Incline Press", 0, 30.0, 10, 8.0);
        var workout = new HevyWorkoutsResponse.HevyWorkout(
            "w_99",
            "Chest & Shoulders",
            "2026-10-30T10:00:00Z",
            "2026-10-30T11:00:00Z",
            List.of(set1)
        );
        var response = new HevyWorkoutsResponse(1, 1, List.of(workout));

        when(resilientHevyClient.fetchWorkouts(eq(userId), eq("plain_access_token"), eq(AuthType.OAUTH_CREDENTIALS), isNull()))
            .thenReturn(response);

        HevySyncService.SyncResult result = syncService.syncUserWorkouts(userId);

        assertThat(result.status()).isEqualTo("SYNCED");
        assertThat(result.workoutsSynced()).isEqualTo(1);
        assertThat(result.lastSyncedAt()).isNotNull();

        // Verify event was published
        ArgumentCaptor<WorkoutSyncedEvent> eventCaptor = ArgumentCaptor.forClass(WorkoutSyncedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());

        WorkoutSyncedEvent publishedEvent = eventCaptor.getValue();
        assertThat(publishedEvent.userId()).isEqualTo(userId);
        assertThat(publishedEvent.hevyWorkoutId()).isEqualTo("w_99");
        assertThat(publishedEvent.title()).isEqualTo("Chest & Shoulders");
        assertThat(publishedEvent.sets()).hasSize(1);
        var publishedSet = publishedEvent.sets().getFirst();
        assertThat(publishedSet.exerciseTitle()).isEqualTo("Incline Press");
        assertThat(publishedSet.setType()).isEqualTo(com.barbellic.ingestion.event.SetType.NORMAL);
        assertThat(publishedSet.exerciseIndex()).isEqualTo(0);

        // Verify connection timestamp updated
        verify(connectionRepository).save(connection);
        assertThat(connection.getLastSyncedAt()).isNotNull();
    }

    @Test
    @DisplayName("syncUserWorkouts: skips fetching for CSV_IMPORT auth type")
    void syncUserWorkouts_csvImport_shouldSkip() {
        HevyConnection connection = new HevyConnection(userId, AuthType.CSV_IMPORT, ConnectionStatus.CONNECTED, null);
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));

        HevySyncService.SyncResult result = syncService.syncUserWorkouts(userId);

        assertThat(result.status()).isEqualTo("SKIPPED_CSV");
        assertThat(result.workoutsSynced()).isEqualTo(0);
        verifyNoInteractions(resilientHevyClient);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("syncUserWorkouts: throws 409 Conflict when connection is not CONNECTED")
    void syncUserWorkouts_whenNotConnected_shouldThrowException() {
        HevyConnection connection = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.NEEDS_REAUTH, "hevy_u1");
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));

        assertThatThrownBy(() -> syncService.syncUserWorkouts(userId))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT))
            .hasMessageContaining("not connected");

        verifyNoInteractions(resilientHevyClient);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("syncUserWorkouts: throws 409 Conflict when no stored token exists in Redis")
    void syncUserWorkouts_whenNoTokenInRedis_shouldThrowException() {
        HevyConnection connection = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "hevy_u1");
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:hevy:token:" + userId)).thenReturn(null);

        assertThatThrownBy(() -> syncService.syncUserWorkouts(userId))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT))
            .hasMessageContaining("No stored credentials found");
    }

    @Test
    @DisplayName("syncUserWorkouts: skips publishing event if workout hash already exists in DB")
    void syncUserWorkouts_duplicateWorkout_shouldSkipEventPublication() throws Exception {
        HevyConnection connection = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "hevy_u1");
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:hevy:token:" + userId)).thenReturn("enc_access_token");
        when(encryptor.decrypt("enc_access_token")).thenReturn("plain_access_token");
        var set1 = new HevyWorkoutsResponse.HevySet("Bench Press", 0, 100.0, 5, 9.0);
        var workout = new HevyWorkoutsResponse.HevyWorkout(
            "w_100",
            "Chest Day",
            "2026-10-30T10:00:00Z",
            null,
            List.of(set1)
        );
        var response = new HevyWorkoutsResponse(1, 1, List.of(workout));
        when(resilientHevyClient.fetchWorkouts(eq(userId), eq("plain_access_token"), eq(AuthType.OAUTH_CREDENTIALS), isNull()))
            .thenReturn(response);
        // Pre-existing sync state in DB with matching SHA-256 hash
        String matchingHash = HevySyncService.contentHash(workout);
        HevyWorkoutSyncData existingState = new HevyWorkoutSyncData(userId, "w_100", matchingHash);
        when(syncDataRepository.findById(new HevyWorkoutSyncDataId(userId, "w_100")))
            .thenReturn(Optional.of(existingState));
        HevySyncService.SyncResult result = syncService.syncUserWorkouts(userId);
        assertThat(result.status()).isEqualTo("SYNCED");
        assertThat(result.workoutsSynced()).isEqualTo(0);
        verifyNoInteractions(eventPublisher);
        verify(connectionRepository).save(connection);
    }

    @Test
    @DisplayName("syncUserWorkouts: does not advance lastSyncedAt when Hevy upstream fails")
    void syncUserWorkouts_whenUpstreamUnavailable_shouldNotAdvanceLastSyncedAt() {
        HevyConnection connection = new HevyConnection(userId, AuthType.PRO_API_KEY, ConnectionStatus.CONNECTED, "hevy_u1");
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:hevy:token:" + userId)).thenReturn("enc_pro_key");
        when(encryptor.decrypt("enc_pro_key")).thenReturn("plain_pro_key");
        when(resilientHevyClient.fetchWorkouts(eq(userId), eq("plain_pro_key"), eq(AuthType.PRO_API_KEY), isNull()))
            .thenThrow(new HevyUpstreamUnavailableException("Hevy outage", new RuntimeException("503")));

        assertThatThrownBy(() -> syncService.syncUserWorkouts(userId))
            .isInstanceOf(HevyUpstreamUnavailableException.class);

        assertThat(connection.getLastSyncedAt()).isNull();
        verify(connectionRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    @DisplayName("syncUserWorkouts: bulk sync only enables autoGenerateReview on the latest 5 sessions")
    void syncUserWorkouts_bulkSync_onlyAutoReviewsLatestFiveSessions() throws Exception {
        HevyConnection connection = new HevyConnection(userId, AuthType.PRO_API_KEY, ConnectionStatus.CONNECTED, "hevy_u1");
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:hevy:token:" + userId)).thenReturn("enc_pro_key");
        when(encryptor.decrypt("enc_pro_key")).thenReturn("plain_pro_key");

        List<HevyWorkoutsResponse.HevyWorkout> workouts = new java.util.ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            String day = String.format("2026-10-%02dT10:00:00Z", i);
            workouts.add(new HevyWorkoutsResponse.HevyWorkout(
                "w_" + i,
                "Workout " + i,
                day,
                null,
                List.of(new HevyWorkoutsResponse.HevySet("Bench Press", 0, 80.0 + i, 8, 8.0))
            ));
        }
        // Provide newest -> oldest to also confirm chronological publication ordering
        List<HevyWorkoutsResponse.HevyWorkout> reversed = new java.util.ArrayList<>(workouts);
        java.util.Collections.reverse(reversed);
        when(resilientHevyClient.fetchWorkouts(eq(userId), eq("plain_pro_key"), eq(AuthType.PRO_API_KEY), isNull()))
            .thenReturn(new HevyWorkoutsResponse(1, 1, reversed));

        HevySyncService.SyncResult result = syncService.syncUserWorkouts(userId);
        assertThat(result.workoutsSynced()).isEqualTo(8);

        ArgumentCaptor<WorkoutSyncedEvent> eventCaptor = ArgumentCaptor.forClass(WorkoutSyncedEvent.class);
        verify(eventPublisher, times(8)).publishEvent(eventCaptor.capture());

        List<WorkoutSyncedEvent> published = eventCaptor.getAllValues();
        assertThat(published.get(0).hevyWorkoutId()).isEqualTo("w_1");
        assertThat(published.get(7).hevyWorkoutId()).isEqualTo("w_8");
        assertThat(published.subList(0, 3)).allSatisfy(ev -> assertThat(ev.shouldAutoGenerateReview()).isFalse());
        assertThat(published.subList(3, 8)).allSatisfy(ev -> assertThat(ev.shouldAutoGenerateReview()).isTrue());
    }
}
