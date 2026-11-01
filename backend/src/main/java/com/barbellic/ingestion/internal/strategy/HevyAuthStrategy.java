package com.barbellic.ingestion.internal.strategy;

import java.util.UUID;

public sealed interface HevyAuthStrategy permits
    OAuthCredentialAuth,
    ProApiKeyAuth,
    CsvImportAuth {

    AuthResult authenticate(UUID userId);

    record AuthResult(
        boolean success,
        String hevyUserId,
        String accessToken,
        String refreshToken,
        String errorMessage
    ) {}
}
