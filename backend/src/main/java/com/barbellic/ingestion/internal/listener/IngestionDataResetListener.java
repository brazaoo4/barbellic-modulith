package com.barbellic.ingestion.internal.listener;

import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.repository.HevyWorkoutSyncDataRepository;
import com.barbellic.shared.event.UserTrainingDataClearedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class IngestionDataResetListener {

    private final HevyWorkoutSyncDataRepository syncDataRepository;
    private final HevyConnectionRepository connectionRepository;

    public IngestionDataResetListener(
        HevyWorkoutSyncDataRepository syncDataRepository,
        HevyConnectionRepository connectionRepository
    ) {
        this.syncDataRepository = syncDataRepository;
        this.connectionRepository = connectionRepository;
    }

    @EventListener
    @Transactional
    public void onUserTrainingDataCleared(UserTrainingDataClearedEvent event) {
        syncDataRepository.deleteByUserId(event.userId());
        connectionRepository.findByUserId(event.userId()).ifPresent(conn -> {
            conn.setLastSyncedAt(null);
            connectionRepository.save(conn);
        });
    }
}
