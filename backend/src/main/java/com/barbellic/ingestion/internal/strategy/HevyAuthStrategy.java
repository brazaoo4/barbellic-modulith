package com.barbellic.ingestion.internal.strategy;

public sealed interface HevyAuthStrategy permits
    OAuthCredentialAuth,
    ProApiKeyAuth,
    CsvImportAuth {
}
