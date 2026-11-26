package com.barbellic.identity.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.shared.event.UserTrainingDataClearedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/account")
public class AccountDataController {

    private static final Logger log = LoggerFactory.getLogger(AccountDataController.class);
    private final ApplicationEventPublisher eventPublisher;

    public AccountDataController(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @DeleteMapping("/training-data")
    public ResponseEntity<Void> clearTrainingData(
        @CurrentUser AuthenticatedUser user,
        @RequestParam(defaultValue = "false") boolean includePersonalLogs
    ) {
        log.info("Clearing training data for user {} (includePersonalLogs={})", user.userId(), includePersonalLogs);
        eventPublisher.publishEvent(new UserTrainingDataClearedEvent(user.userId(), includePersonalLogs));
        return ResponseEntity.noContent().build();
    }
}
