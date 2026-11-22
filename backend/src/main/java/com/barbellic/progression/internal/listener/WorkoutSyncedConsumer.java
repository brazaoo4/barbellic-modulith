package com.barbellic.progression.internal.listener;

import com.barbellic.ingestion.event.WorkoutSyncedEvent;
import com.barbellic.progression.internal.service.WorkoutIngestionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
public class WorkoutSyncedConsumer {

    private static final Logger log = LoggerFactory.getLogger(WorkoutSyncedConsumer.class);
    private final WorkoutIngestionService ingestionService;

    WorkoutSyncedConsumer(WorkoutIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @RetryableTopic(attempts = "3", dltTopicSuffix = ".dlt")
    @KafkaListener(topics = "hevy.workouts.synced", groupId = "progression")
    void onWorkoutSynced(WorkoutSyncedEvent event) {
        ingestionService.upsert(event);
    }

    @DltHandler
    void onDeadLetter(WorkoutSyncedEvent event, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("Workout {} for user {} dead-lettered from {}", event.hevyWorkoutId(), event.userId(), topic);
    }
}
