package com.barbellic.ingestion.internal.strategy;

public record CsvImportAuth(
    byte[] csvContent
) implements HevyAuthStrategy {
}
