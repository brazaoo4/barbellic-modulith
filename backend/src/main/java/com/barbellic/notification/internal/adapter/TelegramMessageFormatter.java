package com.barbellic.notification.internal.adapter;

import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TelegramMessageFormatter {

    static final int MAX_MESSAGE_LENGTH = 4096;
    private static final String ELLIPSIS_ESCAPED = "\\.\\.\\.";
    private static final Pattern MARKDOWN_V2_RESERVED = Pattern.compile("([_*\\[\\]()~`>#+\\-=|{}.!])");

    private TelegramMessageFormatter() {
    }

    public static String formatWorkoutAnalysis(FormattedCoachMessage message) {
        StringBuilder sb = new StringBuilder();
        sb.append("*Workout Coaching Report*\n");
        sb.append(escapeMarkdownV2(message.summaryHeadline())).append("\n\n");

        if (message.promptPackOnly() || message.analysisMarkdown() == null || message.analysisMarkdown().isBlank()) {
            sb.append(escapeMarkdownV2("Copy your Portable Prompt Pack in the Barbellic PWA."));
        } else {
            String normalized = message.analysisMarkdown().replace("**", "");
            sb.append(escapeMarkdownV2(normalized));
        }

        if (!message.anomalies().isEmpty()) {
            sb.append("\n\n*Flagged Outliers*");
            for (CoachReportReadyEvent.AnomalyPrompt anomaly : message.anomalies()) {
                String line = String.format(
                    Locale.US,
                    "• %s: %.1f kg vs %.1f kg median (%+.1f%%)",
                    anomaly.exerciseTitle(),
                    anomaly.calculatedE1rm(),
                    anomaly.baselineMedianE1rm(),
                    anomaly.deviationPct()
                );
                sb.append("\n").append(escapeMarkdownV2(line));
            }
        }

        return truncateSafely(sb.toString());
    }

    public static String formatSystemAlert(String alertType, String message) {
        String formatted = "*System Alert:* "
            + escapeMarkdownV2(alertType)
            + "\n"
            + escapeMarkdownV2(message);
        return truncateSafely(formatted);
    }

    public static String escapeMarkdownV2(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String escapedBackslashes = text.replace("\\", "\\\\");
        Matcher matcher = MARKDOWN_V2_RESERVED.matcher(escapedBackslashes);
        return matcher.replaceAll("\\\\$1");
    }

    private static String truncateSafely(String escapedText) {
        if (escapedText.length() <= MAX_MESSAGE_LENGTH) {
            return escapedText;
        }

        int cut = MAX_MESSAGE_LENGTH - ELLIPSIS_ESCAPED.length();
        String prefix = escapedText.substring(0, cut);

        // If we sliced right after an unescaped '\', drop that dangling backslash.
        int trailingBackslashes = 0;
        for (int i = prefix.length() - 1; i >= 0 && prefix.charAt(i) == '\\'; i--) {
            trailingBackslashes++;
        }
        if (trailingBackslashes % 2 != 0) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }

        return prefix + ELLIPSIS_ESCAPED;
    }
}
