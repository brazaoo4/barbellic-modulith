package com.barbellic.identity.internal.repository;

import com.barbellic.identity.internal.domain.RefreshTokenState;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

@Repository
public class RefreshTokenVault {
    private final StringRedisTemplate redis;
    private static final Duration REFRESH_TTL = Duration.ofDays(30);

    public RefreshTokenVault(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public static String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    public void store(String rawToken, UUID userId, UUID familyId) {
        String tokenHash = hashToken(rawToken);
        String tokenKey = "auth:token:" + tokenHash;
        String familyKey = "auth:family:" + familyId;

        redis.opsForHash().put(tokenKey, "userId", userId.toString());
        redis.opsForHash().put(tokenKey, "familyId", familyId.toString());
        redis.opsForHash().put(tokenKey, "used", "false");
        redis.expire(tokenKey, REFRESH_TTL);

        redis.opsForSet().add(familyKey, tokenHash);
        redis.expire(familyKey, REFRESH_TTL);
    }

    public RefreshTokenState find(String rawToken) {
        String tokenHash = hashToken(rawToken);
        String tokenKey = "auth:token:" + tokenHash;

        var entries = redis.opsForHash().entries(tokenKey);
        if (entries.isEmpty()) {
            return null;
        }

        return new RefreshTokenState(
            tokenHash,
            UUID.fromString((String) entries.get("userId")),
            UUID.fromString((String) entries.get("familyId")),
            Boolean.parseBoolean((String) entries.get("used")),
            Instant.now().plus(REFRESH_TTL)
        );
    }

    public boolean markUsed(String rawToken) {
        String tokenHash = hashToken(rawToken);
        String tokenKey = "auth:token:" + tokenHash;
        Boolean claimed = redis.opsForHash().putIfAbsent(tokenKey, "used_claim", "1");
        redis.opsForHash().put(tokenKey, "used", "true");
        return Boolean.TRUE.equals(claimed);
    }

    public void revokeFamily(UUID familyId) {
        String familyKey = "auth:family:" + familyId;
        Set<String> tokenHashes = redis.opsForSet().members(familyKey);
        if (tokenHashes != null) {
            for (String hash : tokenHashes) {
                redis.delete("auth:token:" + hash);
            }
        }
        redis.delete(familyKey);
    }
}
