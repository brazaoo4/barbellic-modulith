package com.barbellic.notification.internal.controller;

import com.barbellic.notification.internal.config.NotificationProperties;
import com.barbellic.notification.internal.dto.TelegramWebhookUpdate;
import com.barbellic.notification.internal.service.TelegramWebhookService;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/v1/webhooks/telegram")
public class TelegramWebhookController {

    private static final String SECRET_HEADER = "X-Telegram-Bot-Api-Secret-Token";

    private final TelegramWebhookService webhookService;
    private final NotificationProperties properties;

    public TelegramWebhookController(
        TelegramWebhookService webhookService,
        NotificationProperties properties
    ) {
        this.webhookService = webhookService;
        this.properties = properties;
    }

    @PostMapping
    public ResponseEntity<Void> handleWebhook(
        @RequestHeader(value = SECRET_HEADER, required = false) @Nullable String secretHeader,
        @RequestBody TelegramWebhookUpdate update
    ) {
        String expected = properties.webhookSecret();
        if (expected == null
            || expected.isBlank()
            || secretHeader == null
            || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                secretHeader.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        webhookService.handleUpdate(update);
        return ResponseEntity.ok().build();
    }
}
