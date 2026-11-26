package com.barbellic.notification.internal.service;

import com.barbellic.shared.event.AnomalyFeedbackEvent;
import com.barbellic.shared.event.InboundAthleteReplyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class NotificationEventPublisher {

    private final ApplicationEventPublisher eventPublisher;

    public NotificationEventPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public void publishInboundReply(InboundAthleteReplyEvent event) {
        eventPublisher.publishEvent(event);
    }

    @Transactional
    public void publishAnomalyFeedback(AnomalyFeedbackEvent event) {
        eventPublisher.publishEvent(event);
    }
}
