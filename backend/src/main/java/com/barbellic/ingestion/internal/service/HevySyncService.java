package com.barbellic.ingestion.internal.service;

import com.barbellic.ingestion.event.WorkoutSyncedEvent;
import com.barbellic.ingestion.internal.client.HevyWorkoutsResponse;
import com.barbellic.ingestion.internal.client.ResilientHevyClient;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.security.AesGcmTokenEncryptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class HevySyncService {
    private static final Logger log = LoggerFactory.getLogger(HevySyncService.class);

    private final HevyConnectionRepository connectionRepository;
    private final StringRedisTemplate redisTemplate;
    private final AesGcmTokenEncryptor encryptor;
    private final ResilientHevyClient resilientHevyClient;
    private final ApplicationEventPublisher eventPublisher;

    public HevySyncService(
        HevyConnectionRepository connectionRepository,
        StringRedisTemplate redisTemplate,
        AesGcmTokenEncryptor encryptor,
        ResilientHevyClient resilientHevyClient,
        ApplicationEventPublisher eventPublisher
    ) {
        this.connectionRepository = connectionRepository;
        this.redisTemplate = redisTemplate;
        this.encryptor = encryptor;
        this.resilientHevyClient = resilientHevyClient;
        this.eventPublisher = eventPublisher;
    }

    public record SyncResult(String status, int workoutsSynced, Instant lastSyncedAt) {}

    @Transactional(noRollbackFor = HevyReauthRequiredException.class)
    public SyncResult syncUserWorkouts(UUID userId) {
        HevyConnection connection = connectionRepository.findByUserId(userId)
            .orElseThrow(() -> new IllegalStateException("No Hevy connection found for user"));

        if (connection.getConnectionStatus() != ConnectionStatus.CONNECTED) {
            throw new IllegalStateException("Hevy connection is not connected. Status: " + connection.getConnectionStatus());
        }

        if (connection.getAuthType() == AuthType.CSV_IMPORT) {
            return new SyncResult("SKIPPED_CSV", 0, connection.getLastSyncedAt());
        }

        String encryptedToken = redisTemplate.opsForValue().get("auth:hevy:token:" + userId);
        if (encryptedToken == null) {
            throw new IllegalStateException("No stored credentials found in Redis for user");
        }

        String token;
        try {
            token = encryptor.decrypt(encryptedToken);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to decrypt stored credentials", e);
        }

        String since = connection.getLastSyncedAt() != null ? connection.getLastSyncedAt().toString() : null;
        HevyWorkoutsResponse response = resilientHevyClient.fetchWorkouts(connection.getUserId(), token, connection.getAuthType(), since);

        int count = 0;
        if (response != null && response.workouts() != null) {
            for (var workout : response.workouts()) {
                List<WorkoutSyncedEvent.SetData> sets = new ArrayList<>();
                if (workout.sets() != null) {
                    for (var s : workout.sets()) {
                        sets.add(new WorkoutSyncedEvent.SetData(
                            s.exerciseTitle(),
                            s.setIndex(),
                            s.weightKg(),
                            s.reps(),
                            s.rpe()
                        ));
                    }
                }

                WorkoutSyncedEvent event = new WorkoutSyncedEvent(
                    userId,
                    workout.id(),
                    workout.title(),
                    Instant.parse(workout.startTime()),
                    workout.endTime() != null ? Instant.parse(workout.endTime()) : null,
                    sets
                );

                String syncHashKey = "sync:hash:" + userId + ":" + workout.id();
                String payloadSignature = workout.id() + ":" + workout.startTime() + ":" + sets.size();
                String previousSignature = redisTemplate.opsForValue().get(syncHashKey);
                if (payloadSignature.equals(previousSignature)) {
                    continue; // Already synced this exact workout state
                }
                eventPublisher.publishEvent(event);
                redisTemplate.opsForValue().set(syncHashKey, payloadSignature, Duration.ofDays(90));
                count++;
            }
        }

        Instant syncTimestamp = Instant.now();
        connection.setLastSyncedAt(syncTimestamp);
        connectionRepository.save(connection);

        log.info("Synced {} workouts for user {}", count, userId);
        return new SyncResult("SYNCED", count, syncTimestamp);
    }
}
