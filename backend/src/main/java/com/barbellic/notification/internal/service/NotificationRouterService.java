package com.barbellic.notification.internal.service;

import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.ingestion.event.SystemAlertEvent;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import com.barbellic.notification.internal.domain.NotificationChannelPort;
import com.barbellic.notification.internal.repository.NotificationConnectionRepository;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class NotificationRouterService {

    private static final Logger log = LoggerFactory.getLogger(NotificationRouterService.class);

    private final Map<ChannelType, NotificationChannelPort> adapters;
    private final NotificationConnectionRepository connectionRepository;
    private final ChannelRateLimiter rateLimiter;
    private final AesGcmSecretEncryptor encryptor;


    public NotificationRouterService(
        List<NotificationChannelPort> channels,
        NotificationConnectionRepository connectionRepository,
        ChannelRateLimiter rateLimiter,
        AesGcmSecretEncryptor encryptor
    ) {
        this.adapters = channels.stream()
            .collect(Collectors.toMap(NotificationChannelPort::supports, Function.identity()));
        this.connectionRepository = connectionRepository;
        this.rateLimiter = rateLimiter;
        this.encryptor = encryptor;
    }

    public void routeCoachReport(CoachReportReadyEvent event) {
        FormattedCoachMessage message = new FormattedCoachMessage(
            event.userId(),
            event.workoutId(),
            event.reportId(),
            event.summaryHeadline(),
            event.promptPackOnly(),
            event.analysisMarkdown(),
            event.anomalies(),
            event.generatedAt()
        );

        dispatch(
            event.userId(),
            (port, dest) -> port.sendWorkoutAnalysis(dest, message)
        );
    }

    public void routeSystemAlert(SystemAlertEvent event) {
        dispatch(
            event.userId(),
            (port, dest) -> port.sendSystemAlert(dest, event.alertCode(), event.message())
        );
    }

    private void dispatch(UUID userId, BiConsumer<NotificationChannelPort, String> action) {
        connectionRepository.findByUserIdAndEnabledTrue(userId).forEach( conn -> {
            NotificationChannelPort port = adapters.get(conn.getChannelType());
            if (port == null || conn.getExternalIdentifier() == null || conn.getExternalIdentifier().isBlank()) {
                return;
            }
            if (!rateLimiter.tryAcquire(userId, conn.getChannelType())) {
                log.warn("Rate limit exceeded for {} notifications for user {}; dropping message", conn.getChannelType(), userId);
                return;
            }
            try {
                String destination = conn.getExternalIdentifier();
                if (conn.getChannelType() == ChannelType.DISCORD) {
                    destination = encryptor.decrypt(destination);
                }
                action.accept(port, destination);
            } catch (RuntimeException e) {
                log.error("Failed to dispatch {} notification for user {}", conn.getChannelType(), userId, e);
            }
        });
    }
}
