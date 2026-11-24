package com.barbellic.notification.internal.listener;

import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.notification.internal.service.NotificationRouterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
public class CoachReportReadyConsumer {

    private static final Logger log = LoggerFactory.getLogger(CoachReportReadyConsumer.class);
    private final NotificationRouterService notificationRouterService;

    public CoachReportReadyConsumer(NotificationRouterService notificationRouterService) {
        this.notificationRouterService = notificationRouterService;
    }

    @RetryableTopic(attempts = "3", dltTopicSuffix = ".dlt")
    @KafkaListener(topics = "hevy.coach.report.ready", groupId = "notification")
    public void onCoachReportReady(CoachReportReadyEvent event) {
        notificationRouterService.routeCoachReport(event);
    }

    @DltHandler
    public void onDeadLetter(
        CoachReportReadyEvent event,
        @Header(KafkaHeaders.RECEIVED_TOPIC) String topic
    ) {
        log.error(
            "Coach report for workout {} (user {}) dead-lettered from {}",
            event.workoutId(),
            event.userId(),
            topic
        );
    }
}
