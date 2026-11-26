package com.barbellic.notification.internal.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_connections")
public class NotificationConnection {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, name = "user_id")
    private UUID userId;

    @Column(nullable = false, name = "channel_type")
    @Enumerated(EnumType.STRING)
    private ChannelType channelType;

    @Column(name = "external_identifier")
    private @Nullable String externalIdentifier;

    @Column(nullable = false)
    private boolean enabled;

    @Column(nullable = false, name = "linked_at")
    private Instant linkedAt;

    @Column(nullable = false, name = "created_at")
    @CreationTimestamp
    private Instant createdAt;

    @Column(nullable = false, name = "updated_at")
    private Instant updatedAt;

    protected NotificationConnection() {}

    public NotificationConnection(
        UUID userId,
        ChannelType channelType,
        @Nullable String externalIdentifier,
        boolean enabled,
        Instant linkedAt
    ) {
        this.userId = userId;
        this.channelType = channelType;
        this.externalIdentifier = externalIdentifier;
        this.enabled = enabled;
        this.linkedAt = linkedAt;
    }

    @PrePersist
    @PreUpdate
    void touchUpdatedAt() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public ChannelType getChannelType() {
        return channelType;
    }

    public @Nullable String getExternalIdentifier() {
        return externalIdentifier;
    }

    public void setExternalIdentifier(@Nullable String externalIdentifier) {
        this.externalIdentifier = externalIdentifier;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getLinkedAt() {
        return linkedAt;
    }

    public void setLinkedAt(Instant linkedAt) {
        this.linkedAt = linkedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
