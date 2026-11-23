package com.barbellic.coach.internal.dto;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.service.AiCoachSettingsService;
import org.jspecify.annotations.Nullable;

public record CoachStatusResponse(
    AiProviderType provider,
    boolean aiEnabled,
    @Nullable String modelName
) {
    public static CoachStatusResponse fromView(AiCoachSettingsService.SettingsView view) {
        boolean enabled = switch (view.provider()) {
            case PROMPT_PACK_ONLY -> false;
            case OLLAMA -> true;
            case GROQ, OPENAI, GEMINI -> view.hasApiKey();
        };
        return new CoachStatusResponse(view.provider(), enabled, view.modelName());
    }
}
