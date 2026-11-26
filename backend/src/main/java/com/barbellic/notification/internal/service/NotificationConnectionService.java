package com.barbellic.notification.internal.service;

import com.barbellic.notification.internal.config.NotificationProperties;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.NotificationConnection;
import com.barbellic.notification.internal.repository.NotificationConnectionRepository;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class NotificationConnectionService {

    private static final Duration LINK_TOKEN_TTL = Duration.ofMinutes(10);
    private static final String TELEGRAM_LINK_KEY_PREFIX = "tg:link:";
    private static final Pattern DISCORD_WEBHOOK_PATTERN = Pattern.compile(
        "^https://(?:discord|discordapp)\\.com/api/webhooks/\\d{17,22}/[A-Za-z0-9_-]{40,120}/?$"
    );

    private final SecureRandom secureRandom = new SecureRandom();
    private final AesGcmSecretEncryptor encryptor;
    private final StringRedisTemplate redisTemplate;
    private final NotificationConnectionRepository notificationConnectionRepository;
    private final NotificationProperties properties;

    public NotificationConnectionService(
        AesGcmSecretEncryptor encryptor,
        StringRedisTemplate redisTemplate,
        NotificationConnectionRepository notificationConnectionRepository,
        NotificationProperties properties
    ) {
        this.encryptor = encryptor;
        this.redisTemplate = redisTemplate;
        this.notificationConnectionRepository = notificationConnectionRepository;
        this.properties = properties;
    }

    public record TelegramLinkInitiation(String linkUrl, long expiresInSeconds) {
    }

    public TelegramLinkInitiation initiateTelegramLink(UUID userId) {
        String rawUsername = properties.botUsername();
        if (!properties.telegram().enabled() || rawUsername == null || rawUsername.isBlank()) {
            throw new IllegalStateException("Telegram integration is not enabled or bot username is not configured");
        }

        byte[] randomBytes = new byte[24];
        secureRandom.nextBytes(randomBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        redisTemplate.opsForValue().set(
            TELEGRAM_LINK_KEY_PREFIX + token,
            userId.toString(),
            LINK_TOKEN_TTL
        );

        String username = rawUsername.startsWith("@") ? rawUsername.substring(1) : rawUsername;
        return new TelegramLinkInitiation(
            "https://t.me/" + username + "?start=" + token,
            LINK_TOKEN_TTL.toSeconds()
        );
    }

    @Transactional
    public Optional<UUID> completeTelegramLink(String token, String chatId) {
        if (token.isBlank() || chatId.isBlank()) {
            return Optional.empty();
        }

        String rawUserId = redisTemplate.opsForValue().getAndDelete(TELEGRAM_LINK_KEY_PREFIX + token);
        if (rawUserId == null) {
            return Optional.empty();
        }

        UUID userId = UUID.fromString(rawUserId);

        notificationConnectionRepository
            .findByChannelTypeAndExternalIdentifier(ChannelType.TELEGRAM, chatId)
            .filter(existing -> !existing.getUserId().equals(userId))
            .ifPresent(notificationConnectionRepository::delete);

        upsertConnection(userId, ChannelType.TELEGRAM, chatId);
        return Optional.of(userId);
    }

    @Transactional
    public void configureDiscordWebhook(UUID userId, String webhookUrl) {
        if (webhookUrl == null || webhookUrl.isBlank()) {
            throw new IllegalArgumentException("Invalid Discord webhook URL");
        }
        String trimmed = webhookUrl.trim();
        if (!DISCORD_WEBHOOK_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Invalid Discord webhook URL");
        }

        String encryptedUrl = encryptor.encrypt(trimmed);
        upsertConnection(userId, ChannelType.DISCORD, encryptedUrl);
    }

    @Transactional(readOnly = true)
    public List<NotificationConnection> listConnections(UUID userId) {
        return notificationConnectionRepository.findByUserId(userId);
    }

    @Transactional
    public void disconnect(UUID userId, ChannelType channel) {
        notificationConnectionRepository.deleteByUserIdAndChannelType(userId, channel);
    }

    private void upsertConnection(UUID userId, ChannelType channel, String externalIdentifier) {
        Instant now = Instant.now();
        NotificationConnection connection = notificationConnectionRepository
            .findByUserIdAndChannelType(userId, channel)
            .orElseGet(() -> new NotificationConnection(userId, channel, externalIdentifier, true, now));

        connection.setExternalIdentifier(externalIdentifier);
        connection.setEnabled(true);
        connection.setLinkedAt(now);
        notificationConnectionRepository.save(connection);
    }
}