package com.barbellic.ingestion.internal.service;

import com.barbellic.ingestion.event.WorkoutSyncedEvent;
import com.barbellic.ingestion.internal.client.HevyWorkoutsResponse;
import com.barbellic.ingestion.internal.client.ResilientHevyClient;
import com.barbellic.ingestion.internal.domain.*;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.repository.HevyWorkoutSyncDataRepository;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import com.barbellic.shared.crypto.SecretEncryptionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class HevySyncService {
    private static final Logger log = LoggerFactory.getLogger(HevySyncService.class);
    private static final Duration SYNC_LOOKBACK = Duration.ofDays(3);
    public static final int MAX_AUTO_AI_REVIEWS_PER_SYNC = 5;

    private record PendingWorkoutEvent(
        HevyWorkoutsResponse.HevyWorkout workout,
        String hash,
        java.util.Optional<HevyWorkoutSyncData> existingState
    ) {}

    private final HevyConnectionRepository connectionRepository;
    private final HevyWorkoutSyncDataRepository syncDataRepository;
    private final StringRedisTemplate redisTemplate;
    private final AesGcmSecretEncryptor encryptor;
    private final ResilientHevyClient resilientHevyClient;
    private final ApplicationEventPublisher eventPublisher;

    public HevySyncService(
        HevyConnectionRepository connectionRepository,
        HevyWorkoutSyncDataRepository syncDataRepository,
        StringRedisTemplate redisTemplate,
        AesGcmSecretEncryptor encryptor,
        ResilientHevyClient resilientHevyClient,
        ApplicationEventPublisher eventPublisher
    ) {
        this.connectionRepository = connectionRepository;
        this.syncDataRepository = syncDataRepository;
        this.redisTemplate = redisTemplate;
        this.encryptor = encryptor;
        this.resilientHevyClient = resilientHevyClient;
        this.eventPublisher = eventPublisher;
    }

    public record SyncResult(String status, int workoutsSynced, Instant lastSyncedAt) {}

    @Transactional(noRollbackFor = HevyReauthRequiredException.class)
    public SyncResult syncUserWorkouts(UUID userId) {
        HevyConnection connection = connectionRepository.findByUserId(userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No Hevy connection found for user"));

        if (connection.getConnectionStatus() != ConnectionStatus.CONNECTED) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Hevy connection is not connected. Status: " + connection.getConnectionStatus()
            );
        }

        if (connection.getAuthType() == AuthType.CSV_IMPORT) {
            return new SyncResult("SKIPPED_CSV", 0, connection.getLastSyncedAt());
        }

        String encryptedToken = redisTemplate.opsForValue().get("auth:hevy:token:" + userId);
        if (encryptedToken == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No stored credentials found in Redis for user");
        }

        String token;
        try {
            token = encryptor.decrypt(encryptedToken);
        } catch (SecretEncryptionException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to decrypt stored credentials", e);
        }

        String since = connection.getLastSyncedAt() != null
            ? connection.getLastSyncedAt().minus(SYNC_LOOKBACK).toString()
            : null;
        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(connection.getUserId(), token, connection.getAuthType(), since);

        int count = 0;
        if (response != null && response.workouts() != null) {
            // Publish oldest -> newest so progression rolling baselines, trends, PRs, and coach 28d volume trends build chronologically.
            List<HevyWorkoutsResponse.HevyWorkout> chronological = new ArrayList<>(response.workouts());
            chronological.sort(java.util.Comparator.comparing(w -> Instant.parse(w.startTime())));

            List<PendingWorkoutEvent> pending = new ArrayList<>();
            for (var workout : chronological) {
                String hash = contentHash(workout);
                var state = syncDataRepository.findById(new HevyWorkoutSyncDataId(userId, workout.id()));
                if (state.isPresent() && state.get().getPayloadHash().equals(hash)) {
                    continue;
                }
                pending.add(new PendingWorkoutEvent(workout, hash, state));
            }

            // Cap automatic LLM calls to the most recent MAX_AUTO_AI_REVIEWS_PER_SYNC sessions so bulk imports don't flood the AI API.
            int autoReviewStartIdx = Math.max(0, pending.size() - MAX_AUTO_AI_REVIEWS_PER_SYNC);
            for (int i = 0; i < pending.size(); i++) {
                var item = pending.get(i);
                var workout = item.workout();
                boolean autoReview = i >= autoReviewStartIdx;

                List<WorkoutSyncedEvent.SetData> sets = new ArrayList<>();
                if (workout.sets() != null) {
                    for (var s : workout.sets()) {
                        sets.add(new WorkoutSyncedEvent.SetData(
                            s.exerciseIndex(),
                            s.exerciseTitle(),
                            s.exerciseTemplateId(),
                            s.setIndex(),
                            s.setType(),
                            s.weightKg(),
                            s.reps(),
                            s.rpe(),
                            s.durationSeconds(),
                            s.distanceMeters(),
                            s.exerciseNotes(),
                            s.supersetId(),
                            s.muscleGroup(),
                            s.equipmentCategory(),
                            s.restSeconds()
                        ));
                    }
                }

                WorkoutSyncedEvent event = new WorkoutSyncedEvent(
                    userId,
                    workout.id(),
                    workout.title(),
                    workout.description(),
                    Instant.parse(workout.startTime()),
                    workout.endTime() != null ? Instant.parse(workout.endTime()) : null,
                    sets,
                    autoReview
                );

                eventPublisher.publishEvent(event);   // outbox row
                syncDataRepository.save(item.existingState().map(s -> s.withHash(item.hash()))
                    .orElseGet(() -> new HevyWorkoutSyncData(userId, workout.id(), item.hash())));  // same transaction
                count++;
            }
        }

        Instant syncTimestamp = Instant.now();
        connection.setLastSyncedAt(syncTimestamp);
        connectionRepository.save(connection);

        log.info("Synced {} workouts for user {}", count, userId);
        return new SyncResult("SYNCED", count, syncTimestamp);
    }

    public static String contentHash(HevyWorkoutsResponse.HevyWorkout w) {
        var canonical = new StringBuilder()
            .append(w.id()).append('|').append(w.title()).append('|')
            .append(w.description()).append('|')
            .append(w.startTime()).append('|').append(w.endTime());
        if (w.sets() != null) {
            for (var s : w.sets()) {
                canonical.append('|')
                    .append(s.exerciseIndex()).append(':')
                    .append(s.exerciseTitle()).append(':')
                    .append(s.exerciseTemplateId()).append(':')
                    .append(s.setIndex()).append(':')
                    .append(s.setType()).append(':')
                    .append(s.weightKg()).append(':')
                    .append(s.reps()).append(':')
                    .append(s.rpe()).append(':')
                    .append(s.durationSeconds()).append(':')
                    .append(s.distanceMeters()).append(':')
                    .append(s.exerciseNotes()).append(':')
                    .append(s.supersetId()).append(':')
                    .append(s.muscleGroup()).append(':')
                    .append(s.equipmentCategory()).append(':')
                    .append(s.restSeconds());
            }
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
