package com.barbellic.notification.internal.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DiscordWebhookPayload(
    String username,
    List<DiscordEmbed> embeds
) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DiscordEmbed(
        String title,
        String description,
        int color,
        @Nullable List<DiscordField> fields,
        String timestamp
    ) {
        public record DiscordField(
            String name,
            String value,
            boolean inline
        ) {}
    }
}
