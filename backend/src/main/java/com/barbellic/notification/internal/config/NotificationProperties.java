package com.barbellic.notification.internal.config;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Objects;

@ConfigurationProperties(prefix = "barbellic.channels")
public record NotificationProperties(
    @Nullable String botUsername,
    @Nullable String botToken,
    @Nullable String webhookSecret,
    int maxWindowMessages,
    TelegramConfig telegram,
    DiscordConfig discord
) {
    public record TelegramConfig(
        boolean enabled,
        String apiBaseUrl
    ) {
        public TelegramConfig {
            apiBaseUrl = (apiBaseUrl != null && !apiBaseUrl.isBlank())
                ? apiBaseUrl
                : "https://api.telegram.org";
        }
    }

    public record DiscordConfig(
        boolean enabled
    ) {
    }

    public NotificationProperties {
        maxWindowMessages = maxWindowMessages > 0 ? maxWindowMessages : 5;
        telegram = Objects.requireNonNullElse(telegram, new TelegramConfig(false, "https://api.telegram.org"));
        discord = Objects.requireNonNullElse(discord, new DiscordConfig(false));
    }
}
