package com.barbellic.notification.internal.adapter;

import com.barbellic.notification.internal.client.TelegramBotApiClient;
import com.barbellic.notification.internal.config.NotificationProperties;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import com.barbellic.notification.internal.domain.NotificationChannelPort;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(prefix = "barbellic.channels.telegram", name = "enabled", havingValue = "true")
public class TelegramNotificationAdapter implements NotificationChannelPort {

    private static final String PARSE_MODE_MARKDOWN_V2 = "MarkdownV2";

    private final TelegramBotApiClient telegramClient;
    private final NotificationProperties properties;

    public TelegramNotificationAdapter(
        TelegramBotApiClient telegramClient,
        NotificationProperties properties
    ) {
        this.telegramClient = telegramClient;
        this.properties = properties;
    }

    @Override
    public ChannelType supports() {
        return ChannelType.TELEGRAM;
    }

    @Override
    public void sendWorkoutAnalysis(String destination, FormattedCoachMessage message) {
        String formattedMessage = TelegramMessageFormatter.formatWorkoutAnalysis(message);
        InlineKeyboardMarkup replyMarkup = buildAnomalyKeyboard(message);

        var req = new TelegramBotApiClient.SendMessageRequest(
            destination,
            formattedMessage,
            PARSE_MODE_MARKDOWN_V2,
            replyMarkup
        );
        telegramClient.sendMessage(requireBotToken(), req);
    }

    @Override
    public void sendSystemAlert(String destination, String alertCode, String alertText) {
        String formattedAlert = TelegramMessageFormatter.formatSystemAlert(alertCode, alertText);
        var req = new TelegramBotApiClient.SendMessageRequest(
            destination,
            formattedAlert,
            PARSE_MODE_MARKDOWN_V2,
            null
        );
        telegramClient.sendMessage(requireBotToken(), req);
    }

    private @Nullable InlineKeyboardMarkup buildAnomalyKeyboard(FormattedCoachMessage message) {
        if (message.anomalies().isEmpty()) {
            return null;
        }
        List<List<InlineKeyboardMarkup.InlineKeyboardButton>> rows = message.anomalies().stream()
            .map(anomaly -> List.of(
                new InlineKeyboardMarkup.InlineKeyboardButton(
                    "🏢 Different Machine / Gym",
                    TelegramCallbackCodec.encode(message.workoutId(), anomaly.exerciseId(), true)
                ),
                new InlineKeyboardMarkup.InlineKeyboardButton(
                    "😓 Fatigued / Real Weight",
                    TelegramCallbackCodec.encode(message.workoutId(), anomaly.exerciseId(), false)
                )
            ))
            .toList();
        return new InlineKeyboardMarkup(rows);
    }

    private String requireBotToken() {
        String token = properties.botToken();
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("Telegram bot token is not configured");
        }
        return token;
    }
}