package com.barbellic.ingestion.internal.poller;


import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.service.HevySyncService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

@Component
public class JitteredWorkoutPoller {

    private static final Logger log = LoggerFactory.getLogger(JitteredWorkoutPoller.class);
    private final HevyConnectionRepository hevyConnectionRepository;
    private final HevySyncService hevySyncService;

    public JitteredWorkoutPoller(
        HevyConnectionRepository hevyConnectionRepository,
        HevySyncService hevySyncService
    ) {
        this.hevyConnectionRepository = hevyConnectionRepository;
        this.hevySyncService = hevySyncService;
    }

    @Scheduled(cron = "0 0,30 * * * *")
    public void pollWorkouts() {
        int jitterSeconds = ThreadLocalRandom.current().nextInt(15, 241);
        try {
            TimeUnit.SECONDS.sleep(jitterSeconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }

        hevyConnectionRepository.findByConnectionStatus(ConnectionStatus.CONNECTED).forEach(conn -> {
            try {
                hevySyncService.syncUserWorkouts(conn.getUserId());
            } catch (Exception e) {
                log.warn("Scheduled sync failed for user {}: {}", conn.getUserId(), e.getMessage());
            }
        });
    }

}
