package com.barbellic.ingestion.internal.service;

public class HevyUpstreamUnavailableException extends RuntimeException {
    public HevyUpstreamUnavailableException(String message) {
        super(message);
    }

    public HevyUpstreamUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
