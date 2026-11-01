package com.barbellic.ingestion.internal.strategy;

public record ProApiKeyAuth(
    String apiKey
) implements HevyAuthStrategy {
}
