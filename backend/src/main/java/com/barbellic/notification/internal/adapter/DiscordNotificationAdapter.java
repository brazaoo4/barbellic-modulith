package com.barbellic.notification.internal.adapter;

import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.DiscordWebhookPayload;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import com.barbellic.notification.internal.domain.NotificationChannelPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;

@Component
@ConditionalOnProperty(prefix = "barbellic.channels.discord", name = "enabled", havingValue = "true")
public class DiscordNotificationAdapter implements NotificationChannelPort {

    private final RestClient restClient;

    public DiscordNotificationAdapter() {
        this(RestClient.builder().build());
    }

    private DiscordNotificationAdapter(RestClient restClient) {
        this.restClient = restClient;
    }

    static DiscordNotificationAdapter withRestClient(RestClient restClient) {
        return new DiscordNotificationAdapter(restClient);
    }

    @Override
    public ChannelType supports() {
        return ChannelType.DISCORD;
    }

    @Override
    public void sendWorkoutAnalysis(String destination, FormattedCoachMessage message) {
        DiscordWebhookPayload payload = DiscordMessageFormatter.formatWorkoutAnalysis(message);
        postWebhook(destination, payload);
    }

    @Override
    public void sendSystemAlert(String destination, String alertCode, String alertText) {
        DiscordWebhookPayload payload = DiscordMessageFormatter.formatSystemAlert(alertCode, alertText);
        postWebhook(destination, payload);
    }

    private void postWebhook(String destination, DiscordWebhookPayload payload) {
        if (destination == null || destination.isBlank()) {
            throw new IllegalArgumentException("Discord webhook URL must not be blank");
        }
        restClient.post()
            .uri(URI.create(destination))
            .contentType(MediaType.APPLICATION_JSON)
            .body(payload)
            .retrieve()
            .toBodilessEntity();
    }
}