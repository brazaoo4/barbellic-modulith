package com.barbellic.coach.internal.dto;

import com.barbellic.coach.internal.domain.AthleteContextDocument;
import com.barbellic.shared.event.ReplyChannel;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AthleteContextNoteResponse(
    @Nullable String id,
    @Nullable UUID relatedWorkoutId,
    ReplyChannel sourceChannel,
    String rawText,
    @Nullable Double extractedSleepHours,
    @Nullable Integer fatigueScore,
    List<String> painLocations,
    Instant createdAt
) {
    public static AthleteContextNoteResponse fromDocument(AthleteContextDocument doc) {
        return new AthleteContextNoteResponse(
            doc.id(),
            doc.relatedWorkoutId(),
            doc.sourceChannel(),
            doc.rawText(),
            doc.extractedSleepHours(),
            doc.fatigueScore(),
            doc.painLocations(),
            doc.createdAt()
        );
    }
}
