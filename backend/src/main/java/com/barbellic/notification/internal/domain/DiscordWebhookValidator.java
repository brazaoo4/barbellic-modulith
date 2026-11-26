package com.barbellic.notification.internal.domain;

import org.jspecify.annotations.Nullable;

import java.util.regex.Pattern;

public final class DiscordWebhookValidator {

    private static final Pattern DISCORD_WEBHOOK_PATTERN = Pattern.compile(
        "^https://(?:discord|discordapp)\\.com/api/webhooks/\\d{17,22}/[A-Za-z0-9_-]{40,120}/?$"
    );

    private DiscordWebhookValidator() {
    }

    public static boolean isValid(@Nullable String webhookUrl) {
        if (webhookUrl == null || webhookUrl.isBlank()) {
            return false;
        }
        return DISCORD_WEBHOOK_PATTERN.matcher(webhookUrl.trim()).matches();
    }

    public static String validateAndNormalize(@Nullable String webhookUrl) {
        if (webhookUrl == null || webhookUrl.isBlank()) {
            throw new IllegalArgumentException("Invalid Discord webhook URL");
        }
        String trimmed = webhookUrl.trim();
        if (!DISCORD_WEBHOOK_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Invalid Discord webhook URL");
        }
        return trimmed;
    }
}
