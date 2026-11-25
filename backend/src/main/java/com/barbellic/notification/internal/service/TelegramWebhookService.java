package com.barbellic.notification.internal.service;

import com.barbellic.notification.internal.adapter.TelegramCallbackCodec;
import com.barbellic.notification.internal.client.TelegramBotApiClient;
import com.barbellic.notification.internal.config.NotificationProperties;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.NotificationConnection;
import com.barbellic.notification.internal.dto.TelegramWebhookUpdate;
import com.barbellic.notification.internal.repository.NotificationConnectionRepository;
import com.barbellic.shared.event.AnomalyFeedbackEvent;
import com.barbellic.shared.event.InboundAthleteReplyEvent;
import com.barbellic.shared.event.ReplyChannel;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class TelegramWebhookService {

    private static final Logger log = LoggerFactory.getLogger(TelegramWebhookService.class);

    private final NotificationConnectionService connectionService;
    private final NotificationConnectionRepository connectionRepository;
    private final TelegramBotApiClient telegramClient;
    private final NotificationProperties properties;
    private final NotificationEventPublisher eventPublisher;

    public TelegramWebhookService(
            NotificationConnectionService connectionService,
            NotificationConnectionRepository connectionRepository,
            TelegramBotApiClient telegramClient,
            NotificationProperties properties,
            NotificationEventPublisher eventPublisher
    ) {
        this.connectionService = connectionService;
        this.connectionRepository = connectionRepository;
        this.telegramClient = telegramClient;
        this.properties = properties;
        this.eventPublisher = eventPublisher;
    }

    public void handleUpdate(TelegramWebhookUpdate update) {
        if (update.message() != null && update.message().text() != null) {
            handleTextMessage(update.message());
        } else if (update.callbackQuery() != null) {
            handleCallbackQuery(update.callbackQuery());
        }
    }

    private void handleTextMessage(TelegramWebhookUpdate.TelegramMessage message) {
        if (message.chat() == null || message.chat().id() == null || message.text() == null) {
            return;
        }
        String chatId = String.valueOf(message.chat().id());
        String text = message.text().trim();

        if (text.equals("/start") || text.startsWith("/start ")) {
            String token = text.length() > "/start".length()
                ? text.substring("/start".length()).trim()
                : "";
            Optional<UUID> linkedUser = connectionService.completeTelegramLink(token, chatId);
            String reply = linkedUser.isPresent()
                ? "✅ Connected to your Barbellic account!"
                : "Link expired or invalid. Please generate a new link in Barbellic Settings.";
            sendPlainReply(chatId, reply);
            return;
        }

        if (text.isEmpty()) {
            return;
        }

        connectionRepository.findByChannelTypeAndExternalIdentifier(ChannelType.TELEGRAM, chatId)
            .filter(NotificationConnection::isEnabled)
            .ifPresent(conn -> eventPublisher.publishInboundReply(new InboundAthleteReplyEvent(
                conn.getUserId(),
                ReplyChannel.TELEGRAM,
                text,
                null,
                message.messageId() != null ? String.valueOf(message.messageId()) : null,
                Instant.now()
            )));
    }

    private void handleCallbackQuery(TelegramWebhookUpdate.TelegramCallbackQuery callbackQuery) {
        String chatId = resolveCallbackChatId(callbackQuery);
        if (chatId == null) {
            return;
        }

        Optional<NotificationConnection> connOpt = connectionRepository
            .findByChannelTypeAndExternalIdentifier(ChannelType.TELEGRAM, chatId)
            .filter(NotificationConnection::isEnabled);
        if (connOpt.isEmpty()) {
            return;
        }

        Optional<TelegramCallbackCodec.DecodedCallback> decodedOpt =
            TelegramCallbackCodec.decode(callbackQuery.data());
        if (decodedOpt.isEmpty()) {
            return;
        }

        NotificationConnection conn = connOpt.get();
        TelegramCallbackCodec.DecodedCallback data = decodedOpt.get();
        Instant now = Instant.now();

        eventPublisher.publishAnomalyFeedback(new AnomalyFeedbackEvent(
            conn.getUserId(),
            data.workoutId(),
            data.exerciseId(),
            data.confirmedAnomaly(),
            now
        ));

        if (!data.confirmedAnomaly()) {
            eventPublisher.publishInboundReply(new InboundAthleteReplyEvent(
                conn.getUserId(),
                ReplyChannel.TELEGRAM,
                "Confirmed real weight / fatigued on flagged exercise.",
                data.workoutId(),
                callbackQuery.id() != null ? "cb:" + callbackQuery.id() : null,
                now
            ));
        }

        if (callbackQuery.id() != null) {
            String toast = data.confirmedAnomaly()
                ? "Marked as equipment/gym outlier"
                : "Logged as real weight & fatigue note";
            answerCallback(callbackQuery.id(), toast);
        }
    }

    private @Nullable String resolveCallbackChatId(TelegramWebhookUpdate.TelegramCallbackQuery callbackQuery) {
        if (callbackQuery.message() != null
            && callbackQuery.message().chat() != null
            && callbackQuery.message().chat().id() != null
        ) {
            return String.valueOf(callbackQuery.message().chat().id());
        }
        if (callbackQuery.from() != null && callbackQuery.from().id() != null) {
            return String.valueOf(callbackQuery.from().id());
        }
        return null;
    }

    private void sendPlainReply(String chatId, String text) {
        String botToken = properties.botToken();
        if (botToken == null || botToken.isBlank()) {
            return;
        }
        try {
            telegramClient.sendMessage(
                botToken,
                new TelegramBotApiClient.SendMessageRequest(chatId, text, null, null)
            );
        } catch (RuntimeException ex) {
            log.warn("Failed to send Telegram reply to chatId={}: {}", chatId, ex.getMessage());
        }
    }

    private void answerCallback(String callbackQueryId, String text) {
        String botToken = properties.botToken();
        if (botToken == null || botToken.isBlank()) {
            return;
        }
        try {
            telegramClient.answerCallbackQuery(
                botToken,
                new TelegramBotApiClient.AnswerCallbackQueryRequest(callbackQueryId, text)
            );
        } catch (RuntimeException ex) {
            log.warn("Failed to answer Telegram callbackQueryId={}: {}", callbackQueryId, ex.getMessage());
        }
    }
}