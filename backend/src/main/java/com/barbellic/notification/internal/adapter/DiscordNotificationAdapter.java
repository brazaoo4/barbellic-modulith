package com.barbellic.notification.internal.adapter;

import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.DiscordWebhookPayload;
import com.barbellic.notification.internal.domain.DiscordWebhookValidator;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import com.barbellic.notification.internal.domain.NotificationChannelPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.function.Predicate;

@Component
@ConditionalOnProperty(prefix = "barbellic.channels.discord", name = "enabled", havingValue = "true")
public class DiscordNotificationAdapter implements NotificationChannelPort {

    private final RestClient restClient;
    private final Predicate<String> webhookValidator;

    public DiscordNotificationAdapter() {
        this(defaultRestClient(), DiscordWebhookValidator::isValid);
    }

    private DiscordNotificationAdapter(RestClient restClient, Predicate<String> webhookValidator) {
        this.restClient = restClient;
        this.webhookValidator = webhookValidator;
    }

    static DiscordNotificationAdapter withRestClient(RestClient restClient) {
        return new DiscordNotificationAdapter(restClient, DiscordWebhookValidator::isValid);
    }

    public static DiscordNotificationAdapter withRestClientAndValidator(
        RestClient restClient,
        Predicate<String> webhookValidator
    ) {
        return new DiscordNotificationAdapter(restClient, webhookValidator);
    }

    private static RestClient defaultRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder()
            .requestFactory(requestFactory)
            .build();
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
        String normalized = destination.trim();
        if (!webhookValidator.test(normalized)) {
            throw new IllegalArgumentException("Invalid Discord webhook URL");
        }
        restClient.post()
            .uri(URI.create(normalized))
            .contentType(MediaType.APPLICATION_JSON)
            .body(payload)
            .retrieve()
            .toBodilessEntity();
    }
}