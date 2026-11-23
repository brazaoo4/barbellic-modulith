package com.barbellic.coach.internal.dto;

import com.barbellic.coach.event.AiProviderType;
import org.jspecify.annotations.Nullable;

public record UpdateAdminCoachSettingsRequest(
    @Nullable AiProviderType provider,
    @Nullable String modelName,
    @Nullable String apiKey
) {
}
