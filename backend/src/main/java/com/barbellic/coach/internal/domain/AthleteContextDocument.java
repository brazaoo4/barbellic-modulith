package com.barbellic.coach.internal.domain;

import com.barbellic.shared.event.ReplyChannel;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Document(collection = "athlete_context_logs")
@CompoundIndex(
    name = "idx_context_user_created",
    def = "{'userId': 1, 'createdAt': -1}"
)
@CompoundIndex(
    name = "idx_context_external_dedup",
    def = "{'userId': 1, 'sourceChannel': 1, 'externalMessageId': 1}",
    unique = true,
    partialFilter = "{'externalMessageId': {'$type': 'string'}}"
)
public record AthleteContextDocument(
    @Id @Nullable String id,
    UUID userId,
    @Nullable UUID relatedWorkoutId,
    ReplyChannel sourceChannel,
    @Nullable String externalMessageId,
    String rawText,
    @Nullable Double extractedSleepHours,
    @Nullable Integer fatigueScore,
    List<String> painLocations,
    @Indexed(name = "idx_context_ttl", expireAfter = "90d")Instant createdAt
    ) {
    public static AthleteContextDocument create(
        UUID userId,
        @Nullable UUID relatedWorkoutId,
        ReplyChannel sourceChannel,
        @Nullable String externalMessageId,
        String rawText,
        AthleteContextExtractor.ExtractedSignals signals,
        Instant createdAt
    ) {
        return new AthleteContextDocument(
            null,
            userId,
            relatedWorkoutId,
            sourceChannel,
            externalMessageId,
            rawText,
            signals.sleepHours(),
            signals.fatigueScore(),
            List.copyOf(signals.painLocations()),
            createdAt.truncatedTo(ChronoUnit.MILLIS)
        );
    }
}
