package com.barbellic.ingestion;

import com.barbellic.ingestion.event.SystemAlertEvent;
import com.barbellic.ingestion.internal.client.HevyApiClient;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.service.HevyReauthRequiredException;
import com.barbellic.ingestion.internal.service.HevyTokenService;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HevyTokenServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private AesGcmSecretEncryptor encryptor;

    @Mock
    private HevyApiClient hevyApiClient;

    @Mock
    private HevyConnectionRepository connectionRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private HevyTokenService tokenService;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        tokenService = new HevyTokenService(redisTemplate, encryptor, hevyApiClient, connectionRepository, eventPublisher);
    }

    @Test
    @DisplayName("storeTokens: encrypts and saves both access and refresh tokens in Redis with TTL")
    void storeTokens_shouldEncryptAndSaveBothTokens() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(encryptor.encrypt("plain_access")).thenReturn("enc_access");
        when(encryptor.encrypt("plain_refresh")).thenReturn("enc_refresh");

        tokenService.storeTokens(userId, "plain_access", "plain_refresh");

        verify(valueOperations).set("auth:hevy:token:" + userId, "enc_access", Duration.ofDays(90));
        verify(valueOperations).set("auth:hevy:refresh:" + userId, "enc_refresh", Duration.ofDays(90));
    }

    @Test
    @DisplayName("refreshUserToken: successfully calls Hevy refresh endpoint and rotates tokens")
    void refreshUserToken_shouldCallHevyAndRotateTokens() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:hevy:refresh:" + userId)).thenReturn("enc_old_refresh");
        when(valueOperations.get("auth:hevy:token:" + userId)).thenReturn("enc_old_access");
        when(encryptor.decrypt("enc_old_refresh")).thenReturn("plain_old_refresh");
        when(encryptor.decrypt("enc_old_access")).thenReturn("plain_old_access");

        var refreshResponse = new HevyApiClient.HevyRefreshTokenResponse("new_access", "new_refresh");
        when(hevyApiClient.refreshWebToken(eq("Bearer plain_old_access"), eq("shelobs_hevy_web"), eq("web"), any(), any()))
            .thenReturn(refreshResponse);

        when(encryptor.encrypt("new_access")).thenReturn("enc_new_access");
        when(encryptor.encrypt("new_refresh")).thenReturn("enc_new_refresh");

        String resultToken = tokenService.refreshUserToken(userId);

        assertThat(resultToken).isEqualTo("new_access");
        verify(valueOperations).set("auth:hevy:token:" + userId, "enc_new_access", Duration.ofDays(90));
        verify(valueOperations).set("auth:hevy:refresh:" + userId, "enc_new_refresh", Duration.ofDays(90));
    }

    @Test
    @DisplayName("refreshUserToken: marks NEEDS_REAUTH and publishes alert when no refresh token exists in Redis")
    void refreshUserToken_whenNoRefreshToken_shouldMarkNeedsReauth() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:hevy:refresh:" + userId)).thenReturn(null);

        HevyConnection connection = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "hevy_u1");
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));

        assertThatThrownBy(() -> tokenService.refreshUserToken(userId))
            .isInstanceOf(HevyReauthRequiredException.class)
            .hasMessageContaining("No refresh token found");

        assertThat(connection.getConnectionStatus()).isEqualTo(ConnectionStatus.NEEDS_REAUTH);
        verify(connectionRepository).save(connection);
        verify(eventPublisher).publishEvent(any(SystemAlertEvent.class));
    }

    @Test
    @DisplayName("refreshUserToken: marks NEEDS_REAUTH and publishes alert when Hevy rejects refresh token with 401")
    void refreshUserToken_whenHevyRejects_shouldMarkNeedsReauth() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:hevy:refresh:" + userId)).thenReturn("enc_refresh");
        when(valueOperations.get("auth:hevy:token:" + userId)).thenReturn("enc_access");
        when(encryptor.decrypt("enc_refresh")).thenReturn("plain_refresh");
        when(encryptor.decrypt("enc_access")).thenReturn("plain_access");

        when(hevyApiClient.refreshWebToken(eq("Bearer plain_access"), eq("shelobs_hevy_web"), eq("web"), any(), any()))
            .thenThrow(new HttpClientErrorException(HttpStatusCode.valueOf(401), "Unauthorized"));

        HevyConnection connection = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "hevy_u1");
        when(connectionRepository.findByUserId(userId)).thenReturn(Optional.of(connection));

        assertThatThrownBy(() -> tokenService.refreshUserToken(userId))
            .isInstanceOf(HevyReauthRequiredException.class)
            .hasMessageContaining("Refresh token invalid");

        assertThat(connection.getConnectionStatus()).isEqualTo(ConnectionStatus.NEEDS_REAUTH);
        verify(connectionRepository).save(connection);
        verify(eventPublisher).publishEvent(any(SystemAlertEvent.class));
    }
}
