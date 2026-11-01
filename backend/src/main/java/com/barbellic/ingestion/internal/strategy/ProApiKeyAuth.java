package com.barbellic.ingestion.internal.strategy;

import java.util.UUID;

public record ProApiKeyAuth(
    String apiKey
) implements HevyAuthStrategy {

    @Override
    public AuthResult authenticate(UUID userId) {
        return null;
    }
}
