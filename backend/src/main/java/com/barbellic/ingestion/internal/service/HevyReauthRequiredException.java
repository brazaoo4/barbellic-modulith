package com.barbellic.ingestion.internal.service;

public class HevyReauthRequiredException extends RuntimeException {
    public HevyReauthRequiredException(String message) {
        super(message);
    }

    public HevyReauthRequiredException(String message, Throwable cause) {
        super(message, cause);
    }
}
