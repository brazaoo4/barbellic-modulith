package com.barbellic.ingestion.internal.service;

import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.provider.HevyTokens;
import com.barbellic.ingestion.internal.provider.PlaywrightRecaptchaProvider;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.strategy.CsvImportAuth;
import com.barbellic.ingestion.internal.strategy.HevyAuthStrategy;
import com.barbellic.ingestion.internal.strategy.OAuthCredentialAuth;
import com.barbellic.ingestion.internal.strategy.ProApiKeyAuth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

@Service
public class ConnectionService {
    private static final Logger log = LoggerFactory.getLogger(ConnectionService.class);

    private final HevySyncCoordinator hevySyncCoordinator;
    private final HevyTokenService hevyTokenService;
    private final HevyConnectionRepository hevyConnectionRepository;
    private final PlaywrightRecaptchaProvider playwrightRecaptchaProvider;

    public ConnectionService(
        HevySyncCoordinator hevySyncCoordinator,
        HevyTokenService hevyTokenService,
        HevyConnectionRepository hevyConnectionRepository,
        PlaywrightRecaptchaProvider playwrightRecaptchaProvider
    ) {
        this.hevySyncCoordinator = hevySyncCoordinator;
        this.hevyTokenService = hevyTokenService;
        this.hevyConnectionRepository = hevyConnectionRepository;
        this.playwrightRecaptchaProvider = playwrightRecaptchaProvider;
    }

    public void linkAccount(UUID userId, HevyAuthStrategy strategy) {
        if (hevyConnectionRepository.findByUserId(userId)
            .filter(conn -> conn.getConnectionStatus() == ConnectionStatus.CONNECTED)
            .isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hevy account is already connected");
        }

        HevyTokens tokens = switch (strategy) {
            case OAuthCredentialAuth(var email, var password) ->
                playwrightRecaptchaProvider.login(email, password);
            case ProApiKeyAuth(var apiKey) ->
                new HevyTokens(apiKey, null, null);
            case CsvImportAuth _ ->
                new HevyTokens(null, null, null);
        };

        AuthType authType = switch (strategy) {
            case OAuthCredentialAuth _ -> AuthType.OAUTH_CREDENTIALS;
            case ProApiKeyAuth _ -> AuthType.PRO_API_KEY;
            case CsvImportAuth _ -> AuthType.CSV_IMPORT;
        };

        if (authType != AuthType.CSV_IMPORT && tokens.accessToken() != null) {
            hevyTokenService.storeTokens(userId, tokens.accessToken(), tokens.refreshToken());
        }

        final String hevyUserId = tokens.hevyUserId();
        HevyConnection connection = hevyConnectionRepository
            .findByUserId(userId)
            .orElseGet(() -> new HevyConnection(
                userId,
                authType,
                ConnectionStatus.CONNECTED,
                hevyUserId)
            );
        connection.setConnectionStatus(ConnectionStatus.CONNECTED);
        connection.setAuthType(authType);
        connection.setHevyUserId(hevyUserId);
        hevyConnectionRepository.save(connection);

        try {
            hevySyncCoordinator.syncUserWorkouts(userId);
        } catch (Exception e) {
            log.warn("Initial auto-sync encountered an issue: {}", e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public ConnectionStatus getStatus(UUID userId) {
        return hevyConnectionRepository.findByUserId(userId)
            .map(HevyConnection::getConnectionStatus)
            .orElse(ConnectionStatus.DISCONNECTED);
    }

    @Transactional(readOnly = true)
    public Optional<HevyConnection> getConnection(UUID userId) {
        return hevyConnectionRepository.findByUserId(userId);
    }

    @Transactional
    public void unlink(UUID userId) {
        hevyTokenService.deleteTokens(userId);
        hevyConnectionRepository.findByUserId(userId).ifPresent(hevyConnection -> {
            hevyConnection.setConnectionStatus(ConnectionStatus.DISCONNECTED);
            hevyConnection.setErrorMessage(null);
            hevyConnectionRepository.save(hevyConnection);
        });
    }
}
