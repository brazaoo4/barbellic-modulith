package com.barbellic.notification.internal.repository;

import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.NotificationConnection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationConnectionRepository extends JpaRepository<NotificationConnection, UUID> {

    List<NotificationConnection> findByUserId(UUID userId);

    Optional<NotificationConnection> findByUserIdAndChannelType(UUID userId, ChannelType channelType);

    List<NotificationConnection> findByUserIdAndEnabledTrue(UUID userId);

    Optional<NotificationConnection> findByChannelTypeAndExternalIdentifier(
        ChannelType channelType, String externalIdentifier);

    void deleteByUserIdAndChannelType(UUID userId, ChannelType channel);
}
