package com.barbellic.notification;

import com.barbellic.notification.internal.config.NotificationProperties;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.NotificationConnection;
import com.barbellic.notification.internal.repository.NotificationConnectionRepository;
import com.barbellic.notification.internal.service.NotificationConnectionService;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationConnectionServiceTest {

    @Mock
    private AesGcmSecretEncryptor encryptor;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private NotificationConnectionRepository connectionRepository;

    private NotificationConnectionService service;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        var properties = new NotificationProperties(
            "@BarbellicTestBot",
            "bot-token",
            "webhook-secret",
            5,
            new NotificationProperties.TelegramConfig(true, "https://api.telegram.org"),
            new NotificationProperties.DiscordConfig(true)
        );
        service = new NotificationConnectionService(encryptor, redisTemplate, connectionRepository, properties);
    }

    @Test
    @DisplayName("initiateTelegramLink: stores 10m Redis key, strips leading @, and returns t.me deep-link")
    void initiateTelegramLink_storesTokenWithTtlAndStripsAt() {
        UUID userId = UUID.randomUUID();

        var result = service.initiateTelegramLink(userId);

        assertThat(result.expiresInSeconds()).isEqualTo(600L);
        assertThat(result.linkUrl()).startsWith("https://t.me/BarbellicTestBot?start=");

        String token = result.linkUrl().substring("https://t.me/BarbellicTestBot?start=".length());
        assertThat(token).matches("^[A-Za-z0-9_-]{32}$");
        verify(valueOperations).set("tg:link:" + token, userId.toString(), Duration.ofMinutes(10));
    }

    @Test
    @DisplayName("initiateTelegramLink: throws IllegalStateException when Telegram is disabled or botUsername blank")
    void initiateTelegramLink_disabledOrBlankUsername_throws() {
        var disabledProps = new NotificationProperties(
            "BarbellicTestBot",
            null,
            null,
            5,
            new NotificationProperties.TelegramConfig(false, "https://api.telegram.org"),
            new NotificationProperties.DiscordConfig(false)
        );
        var disabledService = new NotificationConnectionService(encryptor, redisTemplate, connectionRepository, disabledProps);

        assertThatThrownBy(() -> disabledService.initiateTelegramLink(UUID.randomUUID()))
            .isInstanceOf(IllegalStateException.class);
        verify(valueOperations, never()).set(any(), any(), any(Duration.class));
    }

    @Test
    @DisplayName("completeTelegramLink: consumes token once, unlinks prior owner of chatId, and saves new link")
    void completeTelegramLink_reassignsChatIdFromPreviousUser() {
        UUID previousUserId = UUID.randomUUID();
        UUID newUserId = UUID.randomUUID();
        var existingOtherOwner = new NotificationConnection(previousUserId, ChannelType.TELEGRAM, "chat-999", true, Instant.now());

        when(valueOperations.getAndDelete("tg:link:tok-1")).thenReturn(newUserId.toString());
        when(connectionRepository.findByChannelTypeAndExternalIdentifier(ChannelType.TELEGRAM, "chat-999"))
            .thenReturn(Optional.of(existingOtherOwner));
        when(connectionRepository.findByUserIdAndChannelType(newUserId, ChannelType.TELEGRAM))
            .thenReturn(Optional.empty());

        Optional<UUID> linked = service.completeTelegramLink("tok-1", "chat-999");

        assertThat(linked).contains(newUserId);
        verify(connectionRepository).delete(existingOtherOwner);

        ArgumentCaptor<NotificationConnection> savedCaptor = ArgumentCaptor.forClass(NotificationConnection.class);
        verify(connectionRepository).save(savedCaptor.capture());
        assertThat(savedCaptor.getValue().getUserId()).isEqualTo(newUserId);
        assertThat(savedCaptor.getValue().getChannelType()).isEqualTo(ChannelType.TELEGRAM);
        assertThat(savedCaptor.getValue().getExternalIdentifier()).isEqualTo("chat-999");
        assertThat(savedCaptor.getValue().isEnabled()).isTrue();
    }

    @Test
    @DisplayName("completeTelegramLink: returns empty when token is expired or already consumed")
    void completeTelegramLink_missingOrExpiredToken_returnsEmpty() {
        when(valueOperations.getAndDelete("tg:link:expired")).thenReturn(null);

        Optional<UUID> linked = service.completeTelegramLink("expired", "chat-999");

        assertThat(linked).isEmpty();
        verify(connectionRepository, never()).save(any());
    }

    @Test
    @DisplayName("configureDiscordWebhook: rejects SSRF/non-Discord URLs and encrypts valid ones")
    void configureDiscordWebhook_validatesAndEncrypts() {
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(() -> service.configureDiscordWebhook(userId, "http://localhost:8080/api/webhooks/123456789012345678/abcdefghijklmnopqrstuvwxyz0123456789ABCDEF"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.configureDiscordWebhook(userId, "https://evil.com/api/webhooks/123456789012345678/abcdefghijklmnopqrstuvwxyz0123456789ABCDEF"))
            .isInstanceOf(IllegalArgumentException.class);

        String validUrl = "https://discord.com/api/webhooks/123456789012345678/abcdefghijklmnopqrstuvwxyz0123456789ABCDEF";
        when(encryptor.encrypt(validUrl)).thenReturn("ciphertext-discord");
        when(connectionRepository.findByUserIdAndChannelType(userId, ChannelType.DISCORD)).thenReturn(Optional.empty());

        service.configureDiscordWebhook(userId, validUrl);

        ArgumentCaptor<NotificationConnection> savedCaptor = ArgumentCaptor.forClass(NotificationConnection.class);
        verify(connectionRepository).save(savedCaptor.capture());
        assertThat(savedCaptor.getValue().getExternalIdentifier()).isEqualTo("ciphertext-discord");
    }
}
