package com.barbellic.coach.internal.listener;

import com.barbellic.coach.internal.service.CoachPipelineService;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
public class WorkoutAnalyzedConsumer {

    private static final Logger log = LoggerFactory.getLogger(WorkoutAnalyzedConsumer.class);
    private final CoachPipelineService pipelineService;

    public WorkoutAnalyzedConsumer(CoachPipelineService pipelineService) {
        this.pipelineService = pipelineService;
    }

    @RetryableTopic(attempts = "3", dltTopicSuffix = ".dlt")
    @KafkaListener(topics = "hevy.workouts.analyzed", groupId = "coach")
    public void onWorkoutAnalyzed(WorkoutAnalyzedEvent event) {
        pipelineService.processWorkoutAnalyzed(event);
    }

    @DltHandler
    public void onDeadLetter(
        WorkoutAnalyzedEvent event,
        @Header(KafkaHeaders.RECEIVED_TOPIC) String topic
    ) {
        log.error(
            "Analyzed workout {} for user {} dead-lettered from {}",
            event.workoutId(),
            event.userId(),
            topic
        );
    }
}
