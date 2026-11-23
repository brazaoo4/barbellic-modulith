package com.barbellic.shared.event;

import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.Externalized;

import java.time.Instant;
import java.util.UUID;

@Externalized("hevy.athlete.reply.received::#{#this.userId().toString()}")
public record InboundAthleteReplyEvent(
    UUID userId,
    ReplyChannel channel,
    String rawText,
    @Nullable UUID relatedWorkoutId,
    @Nullable String externalMessageId,
    Instant receivedAt
) {
}
