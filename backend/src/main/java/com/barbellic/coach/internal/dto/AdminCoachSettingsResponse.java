package com.barbellic.coach.internal.dto;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.service.AiCoachSettingsService;
import org.jspecify.annotations.Nullable;

import java.time.Instant;

public record AdminCoachSettingsResponse(
    AiProviderType provider,
    @Nullable String modelName,
    boolean hasApiKey,
    AiCoachSettingsService.SettingsSource source,
    @Nullable Instant updatedAt
) {
    public static AdminCoachSettingsResponse fromView(AiCoachSettingsService.SettingsView view) {
        return new AdminCoachSettingsResponse(
            view.provider(),
            view.modelName(),
            view.hasApiKey(),
            view.source(),
            view.updatedAt()
        );
    }
}
