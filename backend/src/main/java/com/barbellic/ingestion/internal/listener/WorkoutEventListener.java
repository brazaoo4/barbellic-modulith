package com.barbellic.ingestion.internal.listener;

import com.barbellic.ingestion.event.WorkoutSyncedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class WorkoutEventListener {

    private static final Logger log = LoggerFactory.getLogger(WorkoutEventListener.class);

    @EventListener
    public void onWorkoutSynced(WorkoutSyncedEvent event) {
        log.info("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        log.info("🏋️ [INGESTION] Ingested Workout: '{}'", event.title());
        log.info("   UUID:        {}", event.hevyWorkoutId());
        log.info("   Athlete:     {}", event.userId());
        log.info("   Start Time:  {}", event.startTime());
        log.info("   Total Sets:  {}", event.sets().size());

        event.sets().stream()
            .map(WorkoutSyncedEvent.SetData::exerciseTitle)
            .distinct()
            .forEach(ex -> log.info("   • Exercise:  {}", ex));
        log.info("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    }
}
