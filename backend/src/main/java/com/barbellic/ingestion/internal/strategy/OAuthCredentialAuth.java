package com.barbellic.ingestion.internal.strategy;

import java.util.UUID;

public record OAuthCredentialAuth(
    String email,
    String password
) implements HevyAuthStrategy {

    @Override
    public AuthResult authenticate(UUID userId) {
        return null;
    }
}
