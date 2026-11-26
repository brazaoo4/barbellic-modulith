package com.barbellic.notification.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.dto.ConnectionStatusResponse;
import com.barbellic.notification.internal.dto.DiscordWebhookRequest;
import com.barbellic.notification.internal.dto.TelegramInitiateResponse;
import com.barbellic.notification.internal.service.NotificationConnectionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/connections")
public class NotificationConnectionController {

    private final NotificationConnectionService connectionService;

    public NotificationConnectionController(
        NotificationConnectionService connectionService
    ) {
        this.connectionService = connectionService;
    }

    @PostMapping("/telegram/initiate")
    public ResponseEntity<TelegramInitiateResponse> initiateTelegramConnection(
        @CurrentUser AuthenticatedUser user
    ) {
        try {
            var initiation = connectionService.initiateTelegramLink(user.userId());
            return ResponseEntity.ok(new TelegramInitiateResponse(
                initiation.linkUrl(),
                initiation.expiresInSeconds()
            ));
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), ex);
        }
    }

    @GetMapping("/notifications")
    public ResponseEntity<List<ConnectionStatusResponse>> getNotifications(
            @CurrentUser AuthenticatedUser user
    ) {
        List<ConnectionStatusResponse> statuses = connectionService.listConnections(user.userId()).stream()
            .map(conn -> new ConnectionStatusResponse(
                conn.getChannelType(),
                true,
                conn.isEnabled(),
                conn.getLinkedAt()
            ))
            .toList();
        return ResponseEntity.ok(statuses);
    }

    @PutMapping("/discord")
    public ResponseEntity<ConnectionStatusResponse> updateDiscordConnection(
        @CurrentUser AuthenticatedUser user,
        @RequestBody DiscordWebhookRequest request
    ) {
        if (request == null || request.webhookUrl() == null || request.webhookUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "webhookUrl is required");
        }
        try {
            connectionService.configureDiscordWebhook(user.userId(), request.webhookUrl());
            return ResponseEntity.ok(new ConnectionStatusResponse(
                ChannelType.DISCORD,
                true,
                true,
                Instant.now()
            ));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    @DeleteMapping("/notifications/{channel}")
    public ResponseEntity<Void> deleteChannel(
        @CurrentUser AuthenticatedUser user,
        @PathVariable String channel
    ) {
        ChannelType channelType;
        try {
            channelType = ChannelType.valueOf(channel.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported notification channel: " + channel, ex);
        }

        connectionService.disconnect(user.userId(), channelType);
        return ResponseEntity.noContent().build();
    }
}