package com.barbellic.coach.internal.domain;

import com.barbellic.coach.event.AiProviderType;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Document(collection = "ai_coach_settings")
public record AiCoachSettingsDocument(
    @Id String id,
    AiProviderType provider,
    @Nullable String modelName,
    @Nullable String encryptedApiKey,
    @Nullable UUID updatedByUserId,
    Instant updatedAt
) {
    public static final String GLOBAL_ID = "global";

    public static AiCoachSettingsDocument global(
        AiProviderType provider,
        @Nullable String modelName,
        @Nullable String encryptedApiKey,
        UUID updatedByUserId,
        Instant updatedAt
    ) {
        return new AiCoachSettingsDocument(
            GLOBAL_ID,
            provider,
            modelName,
            encryptedApiKey,
            updatedByUserId,
            updatedAt.truncatedTo(ChronoUnit.MILLIS)
        );
    }
}
