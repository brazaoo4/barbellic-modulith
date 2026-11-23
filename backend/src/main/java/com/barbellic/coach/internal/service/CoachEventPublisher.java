package com.barbellic.coach.internal.service;

import com.barbellic.coach.event.CoachReportReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CoachEventPublisher {

    private final ApplicationEventPublisher eventPublisher;

    public CoachEventPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public void publishReportReady(CoachReportReadyEvent event) {
        eventPublisher.publishEvent(event);
    }
}
