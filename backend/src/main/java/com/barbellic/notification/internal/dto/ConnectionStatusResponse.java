package com.barbellic.notification.internal.dto;

import com.barbellic.notification.internal.domain.ChannelType;

import java.time.Instant;

public record ConnectionStatusResponse(
   ChannelType channel,
   boolean connected,
   boolean enabled,
   Instant linkedAt
) {
}
