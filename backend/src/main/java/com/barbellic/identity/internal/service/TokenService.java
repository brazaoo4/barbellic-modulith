package com.barbellic.identity.internal.service;

import com.barbellic.identity.Role;
import com.barbellic.identity.internal.domain.User;
import com.barbellic.identity.internal.repository.RefreshTokenVault;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Function;

@Service
public class TokenService {
    private final JwtEncoder jwtEncoder;
    private final RefreshTokenVault tokenVault;
    private final SecureRandom secureRandom = new SecureRandom();

    public TokenService(JwtEncoder jwtEncoder, RefreshTokenVault tokenVault) {
        this.jwtEncoder = jwtEncoder;
        this.tokenVault = tokenVault;
    }

    public record AuthTokens(String accessToken, String refreshToken) {}

    public AuthTokens createTokenFamily(UUID userId, String email, Role role) {
        UUID familyId = UUID.randomUUID();
        String accessToken = generateAccessToken(userId, email, role);
        String refreshToken = generateOpaqueToken();

        tokenVault.store(refreshToken, userId, familyId);
        return new AuthTokens(accessToken, refreshToken);
    }

    public AuthTokens rotateTokens(String oldRefreshToken, Function<UUID, User> userResolver) {
        var state = tokenVault.find(oldRefreshToken);
        if (state == null) {
            throw new SecurityException("Invalid refresh token");
        }

        if (state.used()) {
            tokenVault.revokeFamily(state.familyId());
            throw new SecurityException("Replay attack detected. Token family invalidated.");
        }

        var user = userResolver.apply(state.userId());
        if (user == null || !user.isEnabled()) {
            tokenVault.revokeFamily(state.familyId());
            throw new SecurityException("User account is inactive or no longer exists.");
        }

        tokenVault.markUsed(oldRefreshToken);

        String newAccessToken = generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        String newRefreshToken = generateOpaqueToken();
        tokenVault.store(newRefreshToken, user.getId(), state.familyId());

        return new AuthTokens(newAccessToken, newRefreshToken);
    }

    public void revokeFamily(String rawRefreshToken) {
        var state = tokenVault.find(rawRefreshToken);
        if (state != null) {
            tokenVault.revokeFamily(state.familyId());
        }
    }

    private String generateAccessToken(UUID userId, String email, Role role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("barbellic")
            .issuedAt(now)
            .expiresAt(now.plus(15, ChronoUnit.MINUTES))
            .subject(userId.toString())
            .claim("email", email)
            .claim("role", role.name())
            .build();

        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private String generateOpaqueToken() {
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }
}
