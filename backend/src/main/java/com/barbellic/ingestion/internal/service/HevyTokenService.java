package com.barbellic.ingestion.internal.service;

import com.barbellic.ingestion.internal.client.HevyApiClient;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.security.AesGcmTokenEncryptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.util.UUID;

@Service
public class HevyTokenService {

    private static final Logger log = LoggerFactory.getLogger(HevyTokenService.class.getName());
    private static final String WEB_API_KEY = "shelobs_hevy_web";

    private final StringRedisTemplate redisTemplate;
    private final AesGcmTokenEncryptor encryptor;
    private final HevyApiClient hevyApiClient;
    private final HevyConnectionRepository connectionRepository;

    public HevyTokenService(
        StringRedisTemplate redisTemplate,
        AesGcmTokenEncryptor encryptor,
        HevyApiClient hevyApiClient,
        HevyConnectionRepository connectionRepository
    ) {
        this.redisTemplate = redisTemplate;
        this.encryptor = encryptor;
        this.hevyApiClient = hevyApiClient;
        this.connectionRepository = connectionRepository;
    }

    public void storeTokens(UUID userId, String accessToken, String refreshToken) {
        try {
            redisTemplate.opsForValue().set("auth:hevy:token:" + userId, encryptor.encrypt(accessToken));
            if (refreshToken != null) {
                redisTemplate.opsForValue().set("auth:hevy:refresh:" + userId, encryptor.encrypt(refreshToken));
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to encrypt and store Hevy tokens.", e);
        }
    }

    public String refreshUserToken(UUID userId) {
        String encryptedRefresh = redisTemplate.opsForValue().get("auth:hevy:refresh:" + userId);
        if (encryptedRefresh == null) {
            markNeedsReauth(userId, "No refresh token available");
            throw new IllegalStateException("No refresh token found for user " + userId);
        }

        try {
            String refreshToken = encryptor.decrypt(encryptedRefresh);
            HevyApiClient.HevyRefreshTokenResponse response = hevyApiClient.refreshWebToken(
                WEB_API_KEY,
                "web",
                new HevyApiClient.HevyRefreshTokenRequest(refreshToken)
            );

            if (response == null || response.accessToken() == null) {
                markNeedsReauth(userId, "Empty response from token refresh");
                throw new IllegalStateException("Failed to refresh token: empty response");
            }
            // Save rotated tokens back into Redis
            storeTokens(userId, response.accessToken(), response.refreshToken());
            log.info("Successfully refreshed and rotated Hevy access token for user {}", userId);
            return response.accessToken();
        } catch (HttpClientErrorException e) {
            markNeedsReauth(userId, "Refresh token expired or revoked by Hevy: " + e.getMessage());
            throw new IllegalStateException("Refresh token invalid", e);
        } catch (Exception e) {
            throw new RuntimeException("Unexpected error refreshing token", e);
        }
    }
    private void markNeedsReauth(UUID userId, String error) {
        log.warn("Marking connection as NEEDS_REAUTH for user {}: {}", userId, error);
        connectionRepository.findByUserId(userId).ifPresent(conn -> {
            conn.setConnectionStatus(ConnectionStatus.NEEDS_REAUTH);
            conn.setErrorMessage(error);
            connectionRepository.save(conn);
        });
    }
}
