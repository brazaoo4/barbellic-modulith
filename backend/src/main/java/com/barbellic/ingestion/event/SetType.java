package com.barbellic.ingestion.event;

public enum SetType {
    WARMUP,
    NORMAL,
    FAILURE,
    DROPSET,
    UNKNOWN;

    public static SetType fromString(String value) {
        if (value == null || value.isBlank()) {
            return NORMAL;
        }
        return switch (value.trim().toLowerCase()) {
            case "warmup", "warm_up" -> WARMUP;
            case "normal" -> NORMAL;
            case "failure" -> FAILURE;
            case "dropset", "drop_set" -> DROPSET;
            default -> UNKNOWN;
        };
    }
}
