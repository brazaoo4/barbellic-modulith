package com.barbellic.progression.internal.listener;

import com.barbellic.progression.internal.service.ProgressionDashboardService;
import com.barbellic.shared.event.AnomalyFeedbackEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
public class AnomalyFeedbackConsumer {

    private static final Logger log = LoggerFactory.getLogger(AnomalyFeedbackConsumer.class);
    private final ProgressionDashboardService progressionDashboardService;

    public AnomalyFeedbackConsumer(ProgressionDashboardService progressionDashboardService) {
        this.progressionDashboardService = progressionDashboardService;
    }

    @RetryableTopic(attempts = "3", dltTopicSuffix = ".dlt")
    @KafkaListener(topics = "hevy.anomaly.feedback", groupId = "progression")
    void onAnomalyFeedback(AnomalyFeedbackEvent event) {
        progressionDashboardService.resolveWorkoutExerciseAnomaly(
            event.userId(),
            event.workoutId(),
            event.exerciseId(),
            event.confirmedAnomaly()
        );
    }

    @DltHandler
    void onDeadLetter(AnomalyFeedbackEvent event, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error(
            "Failed to process AnomalyFeedbackEvent after retries on topic={} userId={} workoutId={} exerciseId={}",
            topic,
            event.userId(),
            event.workoutId(),
            event.exerciseId()
        );
    }
}
