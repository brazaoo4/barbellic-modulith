package com.barbellic.ingestion.internal.service;

import com.barbellic.ingestion.event.SystemAlertEvent;
import com.barbellic.ingestion.internal.client.HevyApiClient;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class HevyTokenService {

    private static final Logger log = LoggerFactory.getLogger(HevyTokenService.class.getName());
    private static final String WEB_API_KEY = "shelobs_hevy_web";
    private static final Duration TOKEN_VAULT_TTL = Duration.ofDays(90);

    private final StringRedisTemplate redisTemplate;
    private final AesGcmSecretEncryptor encryptor;
    private final HevyApiClient hevyApiClient;
    private final HevyConnectionRepository connectionRepository;
    private final ApplicationEventPublisher eventPublisher;

    public HevyTokenService(
        StringRedisTemplate redisTemplate,
        AesGcmSecretEncryptor encryptor,
        HevyApiClient hevyApiClient,
        HevyConnectionRepository connectionRepository,
        ApplicationEventPublisher eventPublisher
    ) {
        this.redisTemplate = redisTemplate;
        this.encryptor = encryptor;
        this.hevyApiClient = hevyApiClient;
        this.connectionRepository = connectionRepository;
        this.eventPublisher = eventPublisher;
    }

    public void storeTokens(UUID userId, String accessToken, @Nullable String refreshToken) {
        try {
            redisTemplate.opsForValue().set(
                "auth:hevy:token:" + userId,
                encryptor.encrypt(accessToken),
                TOKEN_VAULT_TTL
            );
            if (refreshToken != null) {
                redisTemplate.opsForValue().set(
                    "auth:hevy:refresh:" + userId,
                    encryptor.encrypt(refreshToken),
                    TOKEN_VAULT_TTL
                );
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to encrypt and store Hevy tokens.", e);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String refreshUserToken(UUID userId) {
        String encryptedRefresh = redisTemplate.opsForValue().get("auth:hevy:refresh:" + userId);
        if (encryptedRefresh == null) {
            markNeedsReauth(userId, "No refresh token available");
            throw new HevyReauthRequiredException("No refresh token found for user " + userId);
        }

        try {
            String refreshToken = encryptor.decrypt(encryptedRefresh);
            String encryptedAccess = redisTemplate.opsForValue().get("auth:hevy:token:" + userId);
            String authHeader = encryptedAccess != null ? "Bearer " + encryptor.decrypt(encryptedAccess) : null;
            String clientTime = String.valueOf(System.currentTimeMillis() / 1000.0);
            HevyApiClient.HevyRefreshTokenResponse response = hevyApiClient.refreshWebToken(
                authHeader,
                WEB_API_KEY,
                "web",
                clientTime,
                new HevyApiClient.HevyRefreshTokenRequest(refreshToken)
            );

            if (response == null || response.accessToken() == null) {
                markNeedsReauth(userId, "Empty response from token refresh");
                throw new HevyReauthRequiredException("Failed to refresh token: empty response");
            }
            storeTokens(userId, response.accessToken(), response.refreshToken());
            log.info("Successfully refreshed and rotated Hevy access token for user {}", userId);
            return response.accessToken();
        } catch (HttpClientErrorException e) {
            markNeedsReauth(userId, "Refresh token expired or revoked by Hevy: " + e.getMessage());
            throw new HevyReauthRequiredException("Refresh token invalid", e);
        } catch (HevyReauthRequiredException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Unexpected error refreshing token", e);
        }
    }

    public void deleteTokens(UUID userId) {
        redisTemplate.delete(List.of(
            "auth:hevy:token:" + userId,
            "auth:hevy:refresh:" + userId
        ));
    }

    private void markNeedsReauth(UUID userId, String error) {
        log.warn("Marking connection as NEEDS_REAUTH for user {}: {}", userId, error);
        connectionRepository.findByUserId(userId).ifPresent(conn -> {
            conn.setConnectionStatus(ConnectionStatus.NEEDS_REAUTH);
            conn.setErrorMessage(error);
            connectionRepository.save(conn);
        });
        eventPublisher.publishEvent(new SystemAlertEvent(
            userId,
            "HEVY_REAUTH_REQUIRED",
            "Your Hevy session has expired and requires re-authentication.",
            Instant.now()
        ));
    }
}
