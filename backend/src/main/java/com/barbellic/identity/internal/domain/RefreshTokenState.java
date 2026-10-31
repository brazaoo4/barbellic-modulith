package com.barbellic.identity.internal.domain;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

public record RefreshTokenState(
    String tokenHash,
    UUID userId,
    UUID familyId,
    boolean used,
    Instant expiresAt
) implements Serializable {
}
