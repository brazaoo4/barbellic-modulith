package com.barbellic.notification.internal.adapter;

import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.notification.internal.domain.DiscordWebhookPayload;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class DiscordMessageFormatter {

    static final int MAX_TITLE_LENGTH = 256;
    static final int MAX_DESCRIPTION_LENGTH = 4096;
    static final int MAX_FIELD_NAME_LENGTH = 256;
    static final int MAX_FIELD_VALUE_LENGTH = 1024;
    static final int MAX_FIELDS = 25;
    static final int MAX_EMBED_TOTAL_CHARS = 6000;

    private static final String BOT_USERNAME = "Barbellic Coach";
    private static final int COLOR_GREEN = 3066993;   // 0x2ECC71
    private static final int COLOR_YELLOW = 15844367; // 0xF1C40F
    private static final int COLOR_RED = 15158332;    // 0xE74C3C

    private DiscordMessageFormatter() {
    }

    public static DiscordWebhookPayload formatWorkoutAnalysis(FormattedCoachMessage message) {
        String description = (message.promptPackOnly() || message.analysisMarkdown() == null || message.analysisMarkdown().isBlank())
            ? "Copy your Portable Prompt Pack in the Barbellic PWA."
            : message.analysisMarkdown();

        List<DiscordWebhookPayload.DiscordEmbed.DiscordField> fields = new ArrayList<>();
        if (!message.summaryHeadline().isBlank()) {
            fields.add(new DiscordWebhookPayload.DiscordEmbed.DiscordField(
                truncate("Summary", MAX_FIELD_NAME_LENGTH),
                truncate(message.summaryHeadline(), MAX_FIELD_VALUE_LENGTH),
                false
            ));
        }

        if (!message.anomalies().isEmpty()) {
            StringBuilder outliers = new StringBuilder();
            for (CoachReportReadyEvent.AnomalyPrompt anomaly : message.anomalies()) {
                if (!outliers.isEmpty()) {
                    outliers.append('\n');
                }
                outliers.append(String.format(
                    Locale.US,
                    "• %s: %.1f kg vs %.1f kg median (%+.1f%%)",
                    anomaly.exerciseTitle(),
                    anomaly.calculatedE1rm(),
                    anomaly.baselineMedianE1rm(),
                    anomaly.deviationPct()
                ));
            }
            fields.add(new DiscordWebhookPayload.DiscordEmbed.DiscordField(
                truncate("Flagged Outliers", MAX_FIELD_NAME_LENGTH),
                truncate(outliers.toString(), MAX_FIELD_VALUE_LENGTH),
                false
            ));
        }

        int color = message.anomalies().isEmpty() ? COLOR_GREEN : COLOR_YELLOW;
        List<DiscordWebhookPayload.DiscordEmbed.DiscordField> cappedFields = fields.isEmpty()
            ? null
            : List.copyOf(fields.subList(0, Math.min(fields.size(), MAX_FIELDS)));

        String title = truncate("Workout Coaching Report", MAX_TITLE_LENGTH);
        int fieldsChars = cappedFields == null
            ? 0
            : cappedFields.stream().mapToInt(f -> f.name().length() + f.value().length()).sum();
        int maxAllowedDescription = Math.min(
            MAX_DESCRIPTION_LENGTH,
            Math.max(0, MAX_EMBED_TOTAL_CHARS - title.length() - fieldsChars)
        );

        var embed = new DiscordWebhookPayload.DiscordEmbed(
            title,
            truncate(description, maxAllowedDescription),
            color,
            cappedFields,
            message.generatedAt().toString()
        );
        return new DiscordWebhookPayload(BOT_USERNAME, List.of(embed));
    }

    public static DiscordWebhookPayload formatSystemAlert(String alertCode, String alertText) {
        String title = truncate("System Alert: " + alertCode, MAX_TITLE_LENGTH);
        int maxAllowedDescription = Math.min(
            MAX_DESCRIPTION_LENGTH,
            Math.max(0, MAX_EMBED_TOTAL_CHARS - title.length())
        );
        var embed = new DiscordWebhookPayload.DiscordEmbed(
            title,
            truncate(alertText, maxAllowedDescription),
            COLOR_RED,
            null,
            Instant.now().toString()
        );
        return new DiscordWebhookPayload(BOT_USERNAME, List.of(embed));
    }

    private static String truncate(@Nullable String text, int maxLength) {
        if (text == null || maxLength <= 0) {
            return "";
        }
        if (text.length() <= maxLength) {
            return text;
        }
        if (maxLength <= 3) {
            return text.substring(0, maxLength);
        }
        return text.substring(0, maxLength - 3) + "...";
    }
}