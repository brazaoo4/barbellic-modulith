package com.barbellic.ingestion.internal.poller;

import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.service.HevySyncCoordinator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class JitteredWorkoutPoller {

    private static final Logger log = LoggerFactory.getLogger(JitteredWorkoutPoller.class);
    private static final int MIN_JITTER_SECONDS = 15;
    private static final int MAX_JITTER_SECONDS_EXCLUSIVE = 241;
    private static final int MAX_CONCURRENT_USER_SYNCS = 4;

    private final HevyConnectionRepository hevyConnectionRepository;
    private final HevySyncCoordinator hevySyncCoordinator;
    private final TaskScheduler taskScheduler;

    public JitteredWorkoutPoller(
        HevyConnectionRepository hevyConnectionRepository,
        HevySyncCoordinator hevySyncCoordinator,
        TaskScheduler taskScheduler
    ) {
        this.hevyConnectionRepository = hevyConnectionRepository;
        this.hevySyncCoordinator = hevySyncCoordinator;
        this.taskScheduler = taskScheduler;
    }

    @Scheduled(cron = "0 0,30 * * * *")
    public void pollWorkouts() {
        int jitterSeconds = ThreadLocalRandom.current().nextInt(MIN_JITTER_SECONDS, MAX_JITTER_SECONDS_EXCLUSIVE);
        Instant scheduledAt = Instant.now().plusSeconds(jitterSeconds);
        taskScheduler.schedule(this::runPollCycle, scheduledAt);
        log.debug("Scheduled non-blocking Hevy poll cycle in {}s at {}", jitterSeconds, scheduledAt);
    }

    void runPollCycle() {
        List<HevyConnection> connected = hevyConnectionRepository.findByConnectionStatus(ConnectionStatus.CONNECTED);
        if (connected.isEmpty()) {
            return;
        }

        Semaphore concurrencyLimiter = new Semaphore(MAX_CONCURRENT_USER_SYNCS);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (HevyConnection conn : connected) {
                UUID userId = conn.getUserId();
                executor.submit(() -> syncWithLimiter(userId, concurrencyLimiter));
            }
        }
    }

    private void syncWithLimiter(UUID userId, Semaphore concurrencyLimiter) {
        boolean acquired = false;
        try {
            concurrencyLimiter.acquire();
            acquired = true;
            hevySyncCoordinator.syncUserWorkouts(userId);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Scheduled sync interrupted for user {}", userId);
        } catch (Exception e) {
            log.warn("Scheduled sync failed for user {}: {}", userId, e.getMessage());
        } finally {
            if (acquired) {
                concurrencyLimiter.release();
            }
        }
    }
}
