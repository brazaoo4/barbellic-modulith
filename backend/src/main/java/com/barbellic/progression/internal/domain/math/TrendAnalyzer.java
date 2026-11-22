package com.barbellic.progression.internal.domain.math;

import com.barbellic.progression.event.TrendStatus;

import java.util.List;

public class TrendAnalyzer {

    public static final int DEFAULT_WINDOW = 5;
    public static final double THRESHOLD_PCT = 1.0;

    private TrendAnalyzer() {}

    /**
     * @param sessions ordered oldest -> newest, one entry per session (best working-set e1RM)
     * @param window number of recent sessions to compare (typically 5)
     */
    public static TrendStatus classify(List<SessionBest> sessions, int window) {
        if (sessions == null || window < 2 || sessions.size() < window) {
            return TrendStatus.INSUFFICIENT;
        }

        var recent = sessions.subList(sessions.size() - window, sessions.size());
        int half = window / 2;

        double firstHalfAvg = average(recent.subList(0, half));
        double secondHalfAvg = average(recent.subList(window - half, window));
        if (firstHalfAvg <= 0) {
            return TrendStatus.INSUFFICIENT;
        }

        double changePct = ((secondHalfAvg - firstHalfAvg) / firstHalfAvg) * 100.0;

        if (changePct >= THRESHOLD_PCT) {
            return TrendStatus.GAINING;
        }
        if (changePct <= -THRESHOLD_PCT) {
            return TrendStatus.DECLINING;
        }
        return TrendStatus.PLATEAU;
    }

    private static double average(List<SessionBest> slice) {
        return slice.stream()
            .mapToDouble(SessionBest::e1rmKg)
            .average()
            .orElse(0.0);
    }
}
