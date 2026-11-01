package com.barbellic.ingestion.internal.provider;

public record HevyTokens (
    String accessToken,
    String refreshToken,
    String hevyUserId
) {}