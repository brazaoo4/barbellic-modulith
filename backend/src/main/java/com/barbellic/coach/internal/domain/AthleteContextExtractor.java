package com.barbellic.coach.internal.domain;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AthleteContextExtractor {

    private static final Pattern SLEEP_PATTERN = Pattern.compile(
        "(?:slept|sleep(?:ing)?\\s*(?:for|was|of|:|=)?)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:h|hr|hrs|hours?)\\b"
            + "|\\b(\\d+(?:[.,]\\d+)?)\\s*(?:h|hr|hrs|hours?)\\s*(?:of\\s*)?sleep\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern FATIGUE_RATIO_PATTERN = Pattern.compile(
        "\\b(?:fatigue|tiredness|soreness|rpe)\\s*(?:is|:|=|at)?\\s*(\\d{1,2})\\s*/\\s*10\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern ENERGY_RATIO_PATTERN = Pattern.compile(
        "\\b(?:energy|readiness|recovery)\\s*(?:is|:|=|at)?\\s*(\\d{1,2})\\s*/\\s*10\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PAIN_INDICATOR_PATTERN = Pattern.compile(
        "\\b(?:pain|painful|sore|soreness|ache|aches|aching|hurt|hurts|hurting|tweaked|tight|tightness"
            + "|stiff|stiffness|strain|strained|discomfort|pinch|pinching|nagging|sharp|tender|injured|injury)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern EXHAUSTED_KEYWORD_PATTERN = Pattern.compile(
        "\\b(?:exhausted|wrecked|fried|destroyed|drained|burnt\\s+out|burned\\s+out|wiped)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern TIRED_KEYWORD_PATTERN = Pattern.compile(
        "\\b(?:tired|fatigued|sluggish|groggy|heavy\\s+legs|rough\\s+sleep)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern FRESH_KEYWORD_PATTERN = Pattern.compile(
        "\\b(?:fresh|rested|energized|great\\s+energy|well\\s+recovered)\\b",
        Pattern.CASE_INSENSITIVE
    );

    // Ordered from multi-word anatomical areas to single-word fallbacks so "lower back" suppresses generic "back".
    private static final List<String> ANATOMICAL_LOCATIONS = List.of(
        "lower back",
        "upper back",
        "rotator cuff",
        "shoulder",
        "elbow",
        "wrist",
        "hip",
        "knee",
        "ankle",
        "hamstring",
        "quad",
        "calf",
        "pec",
        "chest",
        "neck",
        "bicep",
        "tricep",
        "forearm",
        "glute",
        "groin",
        "achilles",
        "back"
    );

    private AthleteContextExtractor() {
    }

    public record ExtractedSignals(
        @Nullable Double sleepHours,
        @Nullable Integer fatigueScore,
        List<String> painLocations
    ) {
    }

    public static ExtractedSignals extract(String rawText) {
        if (rawText.isBlank()) {
            return new ExtractedSignals(null, null, List.of());
        }
        return new ExtractedSignals(
            extractSleepHours(rawText),
            extractFatigueScore(rawText),
            extractPainLocations(rawText)
        );
    }

    private static @Nullable Double extractSleepHours(String rawText) {
        Matcher matcher = SLEEP_PATTERN.matcher(rawText);
        if (!matcher.find()) {
            return null;
        }
        String numeric = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
        if (numeric == null) {
            return null;
        }
        double hours = Double.parseDouble(numeric.replace(',', '.'));
        if (hours < 0.0 || hours > 24.0) {
            return null;
        }
        return Math.round(hours * 10.0) / 10.0;
    }

    private static @Nullable Integer extractFatigueScore(String rawText) {
        Matcher fatigueMatcher = FATIGUE_RATIO_PATTERN.matcher(rawText);
        if (fatigueMatcher.find()) {
            int score = Integer.parseInt(fatigueMatcher.group(1));
            return Math.clamp(score, 1, 10);
        }

        Matcher energyMatcher = ENERGY_RATIO_PATTERN.matcher(rawText);
        if (energyMatcher.find()) {
            int energy = Integer.parseInt(energyMatcher.group(1));
            int clampedEnergy = Math.clamp(energy, 1, 10);
            return Math.clamp(11 - clampedEnergy, 1, 10);
        }

        if (EXHAUSTED_KEYWORD_PATTERN.matcher(rawText).find()) {
            return 9;
        }
        if (TIRED_KEYWORD_PATTERN.matcher(rawText).find()) {
            return 7;
        }
        if (FRESH_KEYWORD_PATTERN.matcher(rawText).find()) {
            return 2;
        }
        return null;
    }

    private static List<String> extractPainLocations(String rawText) {
        if (!PAIN_INDICATOR_PATTERN.matcher(rawText).find()) {
            return List.of();
        }
        String normalized = rawText.toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        String remaining = normalized;

        for (String location : ANATOMICAL_LOCATIONS) {
            Pattern p = Pattern.compile("\\b" + Pattern.quote(location) + "s?\\b");
            Matcher m = p.matcher(remaining);
            if (m.find()) {
                matches.add(location);
                remaining = m.replaceAll(" ");
            }
        }
        return List.copyOf(matches);
    }
}
