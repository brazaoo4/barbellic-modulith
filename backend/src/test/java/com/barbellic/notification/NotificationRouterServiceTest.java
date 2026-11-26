package com.barbellic.notification;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.ingestion.event.SystemAlertEvent;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import com.barbellic.notification.internal.domain.NotificationChannelPort;
import com.barbellic.notification.internal.domain.NotificationConnection;
import com.barbellic.notification.internal.repository.NotificationConnectionRepository;
import com.barbellic.notification.internal.service.ChannelRateLimiter;
import com.barbellic.notification.internal.service.NotificationRouterService;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationRouterServiceTest {

    @Mock
    private NotificationConnectionRepository connectionRepository;
    @Mock
    private ChannelRateLimiter rateLimiter;
    @Mock
    private AesGcmSecretEncryptor encryptor;
    @Mock
    private NotificationChannelPort telegramPort;
    @Mock
    private NotificationChannelPort discordPort;

    private NotificationRouterService routerService;

    private final UUID userId = UUID.randomUUID();
    private final UUID workoutId = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-11-24T22:00:00Z");

    @BeforeEach
    void setUp() {
        lenient().when(telegramPort.supports()).thenReturn(ChannelType.TELEGRAM);
        lenient().when(discordPort.supports()).thenReturn(ChannelType.DISCORD);

        routerService = new NotificationRouterService(
            List.of(telegramPort, discordPort),
            connectionRepository,
            rateLimiter,
            encryptor
        );
    }

    private CoachReportReadyEvent sampleReportEvent() {
        return new CoachReportReadyEvent(
            userId,
            workoutId,
            "report-1",
            AiProviderType.GROQ,
            false,
            "**Session Verdict**\nStrong progression.",
            "9200 kg volume | ACWR 1.08 (SWEET_SPOT)",
            List.of(new CoachReportReadyEvent.AnomalyPrompt(
                UUID.randomUUID(), 0, "Cable Row", 120.0, 75.0, 60.0
            )),
            now
        );
    }

    @Test
    @DisplayName("routeCoachReport: dispatches to all enabled channels and decrypts Discord webhook URL")
    void routeCoachReport_multiChannel_dispatchesAndDecryptsDiscord() {
        var tgConn = new NotificationConnection(userId, ChannelType.TELEGRAM, "987654321", true, now);
        var discordConn = new NotificationConnection(userId, ChannelType.DISCORD, "encrypted-webhook", true, now);

        when(connectionRepository.findByUserIdAndEnabledTrue(userId)).thenReturn(List.of(tgConn, discordConn));
        when(rateLimiter.tryAcquire(userId, ChannelType.TELEGRAM)).thenReturn(true);
        when(rateLimiter.tryAcquire(userId, ChannelType.DISCORD)).thenReturn(true);
        when(encryptor.decrypt("encrypted-webhook")).thenReturn("https://discord.com/api/webhooks/123/secret");

        routerService.routeCoachReport(sampleReportEvent());

        ArgumentCaptor<FormattedCoachMessage> tgCaptor = ArgumentCaptor.forClass(FormattedCoachMessage.class);
        verify(telegramPort).sendWorkoutAnalysis(eq("987654321"), tgCaptor.capture());
        verify(discordPort).sendWorkoutAnalysis(eq("https://discord.com/api/webhooks/123/secret"), any());
        verify(encryptor, never()).decrypt("987654321");

        assertThat(tgCaptor.getValue().workoutId()).isEqualTo(workoutId);
        assertThat(tgCaptor.getValue().anomalies()).hasSize(1);
    }

    @Test
    @DisplayName("routeSystemAlert: dispatches alerts to enabled channels")
    void routeSystemAlert_dispatchesToEnabledChannels() {
        var tgConn = new NotificationConnection(userId, ChannelType.TELEGRAM, "987654321", true, now);
        when(connectionRepository.findByUserIdAndEnabledTrue(userId)).thenReturn(List.of(tgConn));
        when(rateLimiter.tryAcquire(userId, ChannelType.TELEGRAM)).thenReturn(true);

        var alert = new SystemAlertEvent(userId, "HEVY_REAUTH_REQUIRED", "Reconnect Hevy in Settings", now);
        routerService.routeSystemAlert(alert);

        verify(telegramPort).sendSystemAlert("987654321", "HEVY_REAUTH_REQUIRED", "Reconnect Hevy in Settings");
        verify(discordPort, never()).sendSystemAlert(any(), any(), any());
    }

    @Test
    @DisplayName("routeCoachReport: skips unregistered adapters without consuming rate-limit quota")
    void routeCoachReport_unregisteredAdapter_skippedWithoutRateLimitCheck() {
        var telegramOnlyRouter = new NotificationRouterService(
            List.of(telegramPort),
            connectionRepository,
            rateLimiter,
            encryptor
        );
        var tgConn = new NotificationConnection(userId, ChannelType.TELEGRAM, "987654321", true, now);
        var discordConn = new NotificationConnection(userId, ChannelType.DISCORD, "encrypted-webhook", true, now);

        when(connectionRepository.findByUserIdAndEnabledTrue(userId)).thenReturn(List.of(tgConn, discordConn));
        when(rateLimiter.tryAcquire(userId, ChannelType.TELEGRAM)).thenReturn(true);

        telegramOnlyRouter.routeCoachReport(sampleReportEvent());

        verify(telegramPort).sendWorkoutAnalysis(eq("987654321"), any());
        verify(rateLimiter, never()).tryAcquire(userId, ChannelType.DISCORD);
        verify(discordPort, never()).sendWorkoutAnalysis(any(), any());
    }

    @Test
    @DisplayName("routeCoachReport: drops rate-limited channel while delivering to other enabled channels")
    void routeCoachReport_rateLimitedChannel_dropsGracefully() {
        var tgConn = new NotificationConnection(userId, ChannelType.TELEGRAM, "987654321", true, now);
        var discordConn = new NotificationConnection(userId, ChannelType.DISCORD, "encrypted-webhook", true, now);

        when(connectionRepository.findByUserIdAndEnabledTrue(userId)).thenReturn(List.of(tgConn, discordConn));
        when(rateLimiter.tryAcquire(userId, ChannelType.TELEGRAM)).thenReturn(false);
        when(rateLimiter.tryAcquire(userId, ChannelType.DISCORD)).thenReturn(true);
        when(encryptor.decrypt("encrypted-webhook")).thenReturn("https://discord.com/api/webhooks/123/secret");

        routerService.routeCoachReport(sampleReportEvent());

        verify(telegramPort, never()).sendWorkoutAnalysis(any(), any());
        verify(discordPort).sendWorkoutAnalysis(eq("https://discord.com/api/webhooks/123/secret"), any());
    }

    @Test
    @DisplayName("routeCoachReport: isolates adapter failures so other enabled channels still deliver")
    void routeCoachReport_adapterFailure_doesNotBlockOtherChannels() {
        var tgConn = new NotificationConnection(userId, ChannelType.TELEGRAM, "987654321", true, now);
        var discordConn = new NotificationConnection(userId, ChannelType.DISCORD, "encrypted-webhook", true, now);

        when(connectionRepository.findByUserIdAndEnabledTrue(userId)).thenReturn(List.of(tgConn, discordConn));
        when(rateLimiter.tryAcquire(userId, ChannelType.TELEGRAM)).thenReturn(true);
        when(rateLimiter.tryAcquire(userId, ChannelType.DISCORD)).thenReturn(true);
        when(encryptor.decrypt("encrypted-webhook")).thenReturn("https://discord.com/api/webhooks/123/secret");
        doThrow(new RuntimeException("Telegram 503")).when(telegramPort).sendWorkoutAnalysis(eq("987654321"), any());

        routerService.routeCoachReport(sampleReportEvent());

        verify(discordPort).sendWorkoutAnalysis(eq("https://discord.com/api/webhooks/123/secret"), any());
    }
}
