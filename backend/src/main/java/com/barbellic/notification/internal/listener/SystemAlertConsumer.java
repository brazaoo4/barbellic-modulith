package com.barbellic.notification.internal.listener;

import com.barbellic.ingestion.event.SystemAlertEvent;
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
public class SystemAlertConsumer {

    private static final Logger log = LoggerFactory.getLogger(SystemAlertConsumer.class);
    private final NotificationRouterService notificationRouterService;

    public SystemAlertConsumer(NotificationRouterService notificationRouterService) {
        this.notificationRouterService = notificationRouterService;
    }

    @RetryableTopic(attempts = "3", dltTopicSuffix = ".dlt")
    @KafkaListener(topics = "hevy.system.alert", groupId = "notification")
    public void onSystemAlert(SystemAlertEvent event) {
        notificationRouterService.routeSystemAlert(event);
    }

    @DltHandler
    public void onDeadLetter(
        SystemAlertEvent event,
        @Header(KafkaHeaders.RECEIVED_TOPIC) String topic
    ) {
        log.error(
            "System alert {} for user {} dead-lettered from {}",
            event.alertCode(),
            event.userId(),
            topic
        );
    }
}
