package com.barbellic.coach.internal.dto;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CoachingReportResponse(
    String reportId,
    UUID workoutId,
    AiProviderType modelProvider,
    boolean fallbackUsed,
    @Nullable String fallbackReason,
    @Nullable String analysisMarkdown,
    String portablePromptPackMarkdown,
    int estimatedPromptTokens,
    Instant generatedAt,
    List<ChatMessageResponse> conversation
) {
    public record ChatMessageResponse(
        String role,
        String content,
        Instant createdAt
    ) {}

    public static CoachingReportResponse fromDocument(AiCoachingReportDocument doc) {
        String id = doc.id() != null ? doc.id() : doc.workoutId().toString();
        List<ChatMessageResponse> chat = doc.safeConversation().stream()
            .map(m -> new ChatMessageResponse(m.role(), m.content(), m.createdAt()))
            .toList();
        return new CoachingReportResponse(
            id,
            doc.workoutId(),
            doc.modelProvider(),
            doc.fallbackUsed(),
            doc.fallbackReason(),
            doc.analysisMarkdown(),
            doc.portablePromptPackMarkdown(),
            doc.estimatedPromptTokens(),
            doc.generatedAt(),
            chat
        );
    }
}
