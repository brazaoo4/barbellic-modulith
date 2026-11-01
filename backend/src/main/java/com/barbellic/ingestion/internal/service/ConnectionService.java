package com.barbellic.ingestion.internal.service;

import com.barbellic.ingestion.internal.controller.HevyConnectionController;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.provider.HevyTokens;
import com.barbellic.ingestion.internal.provider.PlaywrightRecaptchaProvider;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.security.AesGcmTokenEncryptor;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@Transactional
public class ConnectionService {
    private static final Logger log = LoggerFactory.getLogger(ConnectionService.class);

    private final HevySyncService hevySyncService;
    private final HevyTokenService hevyTokenService;
    private final HevyConnectionRepository hevyConnectionRepository;
    private final PlaywrightRecaptchaProvider playwrightRecaptchaProvider;
    private final StringRedisTemplate stringRedisTemplate;

    public ConnectionService(
        HevySyncService hevySyncService,
        HevyTokenService hevyTokenService,
        HevyConnectionRepository hevyConnectionRepository,
        PlaywrightRecaptchaProvider playwrightRecaptchaProvider,
        StringRedisTemplate stringRedisTemplate
    ) {
        this.hevySyncService = hevySyncService;
        this.hevyTokenService = hevyTokenService;
        this.hevyConnectionRepository = hevyConnectionRepository;
        this.playwrightRecaptchaProvider = playwrightRecaptchaProvider;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public void linkAccount(UUID userId, HevyConnectionController.LinkHevyRequest linkHevyRequest) {
        if (hevyConnectionRepository.existsByUserId(userId) && hevyConnectionRepository.findByUserId(userId).get().getConnectionStatus() == ConnectionStatus.CONNECTED) {
            throw new IllegalStateException("Cannot link account with userId " + userId);
        }
        HevyTokens tokens = null;
        switch (linkHevyRequest.authType()) {
            case OAUTH_CREDENTIALS -> {
                tokens = playwrightRecaptchaProvider.login(linkHevyRequest.email(), linkHevyRequest.password());
            }
            case PRO_API_KEY, CSV_IMPORT -> {
                tokens = new HevyTokens(linkHevyRequest.apiKey(), null, null);
            }
        }
        if (linkHevyRequest.authType() != AuthType.CSV_IMPORT) {
            hevyTokenService.storeTokens(userId, tokens.accessToken(), tokens.refreshToken());
        }
        final String hevyUserId = tokens.hevyUserId();
        HevyConnection connection = hevyConnectionRepository
            .findByUserId(userId)
            .orElseGet(() -> new HevyConnection(
                userId,
                linkHevyRequest.authType(),
                ConnectionStatus.CONNECTED,
                hevyUserId)
            );
        connection.setConnectionStatus(ConnectionStatus.CONNECTED);
        connection.setAuthType(linkHevyRequest.authType());
        connection.setHevyUserId(hevyUserId);
        hevyConnectionRepository.save(connection);
        try {
            hevySyncService.syncUserWorkouts(userId);
        } catch (Exception e) {
            log.warn("Initial auto-sync encountered an issue: {}", e.getMessage());
        }
    }

    public ConnectionStatus getStatus(UUID userId) {
        return hevyConnectionRepository.findByUserId(userId)
            .map(HevyConnection::getConnectionStatus)
            .orElse(ConnectionStatus.DISCONNECTED);
    }


    public void unlink(UUID userId) {
        stringRedisTemplate.delete("auth:hevy:token:" + userId);
        hevyConnectionRepository.findByUserId(userId).ifPresent(hevyConnection -> {
            hevyConnection.setConnectionStatus(ConnectionStatus.DISCONNECTED);
            hevyConnectionRepository.save(hevyConnection);
        });
    }

}
