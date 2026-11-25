package com.barbellic.notification;

import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.notification.internal.adapter.TelegramMessageFormatter;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramMessageFormatterTest {

    private static final String RESERVED_CHARS = "_*[]()~`>#+-=|{}.!";

    private static void assertNoUnescapedReservedOutsideStaticHeaders(String formatted) {
        // Strip our own intentional *...* bold headers before checking for unescaped reserved chars.
        String withoutHeaders = formatted
            .replace("*Workout Coaching Report*", "")
            .replace("*Flagged Outliers*", "")
            .replace("*System Alert:*", "");

        for (int i = 0; i < withoutHeaders.length(); i++) {
            char c = withoutHeaders.charAt(i);
            if (c == '\\') {
                assertThat(i + 1).isLessThan(withoutHeaders.length());
                i++; // skip escaped char
                continue;
            }
            assertThat(RESERVED_CHARS.indexOf(c))
                .withFailMessage("Unescaped MarkdownV2 reserved char '%s' at index %d in: %s", c, i, withoutHeaders)
                .isEqualTo(-1);
        }
    }

    @Test
    @DisplayName("escapeMarkdownV2: escapes backslash and all 18 reserved characters without double-escaping")
    void escapeMarkdownV2_escapesAllReservedChars() {
        String raw = "1.08 ACWR | +25.5% / -10% | Squat (Barbell) | cable_row | #1 PR! [ok] {a=b} ~`>\\";

        String escaped = TelegramMessageFormatter.escapeMarkdownV2(raw);

        assertThat(escaped).contains("1\\.08");
        assertThat(escaped).contains("\\+25\\.5%");
        assertThat(escaped).contains("\\-10%");
        assertThat(escaped).contains("Squat \\(Barbell\\)");
        assertThat(escaped).contains("cable\\_row");
        assertThat(escaped).contains("\\#1 PR\\!");
        assertThat(escaped).contains("\\\\");
        assertNoUnescapedReservedOutsideStaticHeaders(escaped);
    }

    @Test
    @DisplayName("formatWorkoutAnalysis: strips LLM **bold**, formats anomalies, and escapes all dynamic content")
    void formatWorkoutAnalysis_formatsAndEscapes() {
        var anomaly = new CoachReportReadyEvent.AnomalyPrompt(
            UUID.randomUUID(), 0, "Lat Pulldown (Cable)", 120.0, 75.0, 60.0
        );
        var msg = new FormattedCoachMessage(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "rep-1",
            "9200 kg volume | ACWR 1.08 (SWEET_SPOT)",
            false,
            "**Session Verdict**\nGreat work on Squat (Barbell) #1!",
            List.of(anomaly),
            Instant.parse("2026-11-25T12:00:00Z")
        );

        String formatted = TelegramMessageFormatter.formatWorkoutAnalysis(msg);

        assertThat(formatted).startsWith("*Workout Coaching Report*\n");
        assertThat(formatted).contains("*Flagged Outliers*");
        assertThat(formatted).contains("Session Verdict");
        assertThat(formatted).doesNotContain("**");
        assertNoUnescapedReservedOutsideStaticHeaders(formatted);
    }

    @Test
    @DisplayName("formatWorkoutAnalysis: promptPackOnly shows PWA prompt pack hint")
    void formatWorkoutAnalysis_promptPackOnly() {
        var msg = new FormattedCoachMessage(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "rep-2",
            "8500 kg volume",
            true,
            null,
            List.of(),
            Instant.now()
        );

        String formatted = TelegramMessageFormatter.formatWorkoutAnalysis(msg);

        assertThat(formatted).contains("Copy your Portable Prompt Pack in the Barbellic PWA\\.");
        assertThat(formatted).doesNotContain("*Flagged Outliers*");
        assertNoUnescapedReservedOutsideStaticHeaders(formatted);
    }

    @Test
    @DisplayName("formatWorkoutAnalysis: truncates 10k-char AI output <= 4096 chars without dangling backslash")
    void formatWorkoutAnalysis_truncatesCleanly() {
        // Repeat dots so every char expands to "\." (2 chars) — stresses boundary slicing on '\'
        String hugeMarkdown = ".".repeat(5000);
        var msg = new FormattedCoachMessage(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "rep-3",
            "10000 kg",
            false,
            hugeMarkdown,
            List.of(),
            Instant.now()
        );

        String formatted = TelegramMessageFormatter.formatWorkoutAnalysis(msg);

        assertThat(formatted.length()).isLessThanOrEqualTo(4096);
        assertThat(formatted).endsWith("\\.\\.\\.");
        assertNoUnescapedReservedOutsideStaticHeaders(formatted);
    }

    @Test
    @DisplayName("formatSystemAlert: escapes alertType and message")
    void formatSystemAlert_escapesDynamicText() {
        String formatted = TelegramMessageFormatter.formatSystemAlert(
            "HEVY_REAUTH_REQUIRED",
            "Token expired (401)! Please reconnect."
        );

        assertThat(formatted).startsWith("*System Alert:* HEVY\\_REAUTH\\_REQUIRED\n");
        assertNoUnescapedReservedOutsideStaticHeaders(formatted);
    }
}
