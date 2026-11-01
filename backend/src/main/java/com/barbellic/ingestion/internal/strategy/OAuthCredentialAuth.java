package com.barbellic.ingestion.internal.strategy;

public record OAuthCredentialAuth(
    String email,
    String password
) implements HevyAuthStrategy {
}
