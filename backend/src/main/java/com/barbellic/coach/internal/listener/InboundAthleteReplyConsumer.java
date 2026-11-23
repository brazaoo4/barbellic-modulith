package com.barbellic.coach.internal.listener;

import com.barbellic.coach.internal.service.AthleteContextService;
import com.barbellic.shared.event.InboundAthleteReplyEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
public class InboundAthleteReplyConsumer {

    private static final Logger log = LoggerFactory.getLogger(InboundAthleteReplyConsumer.class);
    private final AthleteContextService contextService;


    public InboundAthleteReplyConsumer(AthleteContextService contextService) {
        this.contextService = contextService;
    }

    @RetryableTopic(attempts = "3", dltTopicSuffix = ".dlt")
    @KafkaListener(topics = "hevy.athlete.reply.received", groupId = "coach")
    public void onAthleteReply(InboundAthleteReplyEvent event) {
        contextService.recordInboundReply(event);
    }

    @DltHandler
    public void onDeadLetter(
        InboundAthleteReplyEvent event,
        @Header(KafkaHeaders.RECEIVED_TOPIC) String topic
    ) {
        log.error(
            "Inbound athlete reply from {} for user {} dead-lettered from {}",
            event.channel(),
            event.userId(),
            topic
        );
    }
}
