package com.barbellic.ingestion.internal.strategy;

import java.util.UUID;

public record CsvImportAuth(
    byte[] csvContent
) implements HevyAuthStrategy {

    @Override
    public AuthResult authenticate(UUID userId) {
        return null;
    }
}
