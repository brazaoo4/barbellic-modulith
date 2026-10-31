---
title: "Production-Ready JWT Authentication with Spring Boot 4 & Modulith: The Complete Architectural Guide"
published: true
tags: #springboot #java #security #jwt #redis
cover_image: https://raw.githubusercontent.com/spring-projects/spring-boot/main/src/docs/antora/modules/ROOT/assets/images/spring-boot-logo.png
---

Most Spring Boot JWT tutorials online teach patterns that are actively dangerous in production: they store tokens in browser `localStorage`, use outdated password hashing algorithms like BCrypt, sign tokens with symmetric shared secrets, and completely ignore refresh token replay attacks.

If you are building a modern web application or Progressive Web App (PWA), you need an authentication system designed with **defense-in-depth**. 

In this guide, we will break down the complete architecture, cryptography, and implementation of a production-grade authentication engine using **Java 25**, **Spring Boot 4.x**, **Spring Security 7**, **Spring Modulith**, and **Redis**.

---

## 1. Why Typical Spring Boot Tutorials Fail in Production

Before writing a single line of code, let's analyze the critical flaws found in typical tutorials and why our architecture addresses them:

### Flaw 1: Returning JWTs in Response Bodies for `localStorage`
- **The Problem:** When an API returns `{ "accessToken": "ey...", "refreshToken": "..." }`, frontend apps usually store them in `localStorage` or `sessionStorage`. Any script running on the page—whether from an XSS vulnerability, a compromised third-party CDN script, or a rogue npm dependency—can run `localStorage.getItem("accessToken")` and exfiltrate user credentials to a remote server.
- **The Production Fix:** Use **`HttpOnly` Cookies**. The browser's JavaScript engine (`document.cookie`) is physically forbidden from accessing `HttpOnly` cookies. Only the browser's low-level HTTP client attaches them to requests.

### Flaw 2: BCrypt Password Hashing
- **The Problem:** BCrypt was invented in 1999. It is *CPU-intensive* but consumes only 4 KB of memory. Modern GPU clusters and specialized ASIC hardware can compute billions of BCrypt hashes per second, making offline dictionary attacks on leaked database dumps trivial.
- **The Production Fix:** **Argon2id** (winner of the Password Hashing Competition, recommended by OWASP). Argon2id is *memory-hard*: it requires 64 MB of dedicated RAM per hashing operation. A GPU cannot parallelize millions of guesses because its VRAM is exhausted almost instantly.

### Flaw 3: Symmetric JWT Signing (HS256)
- **The Problem:** With HMAC-SHA256 (`HS256`), both the token issuer and any service verifying the token must share the exact same secret key string. If an API gateway, edge proxy, or downstream service needs to verify JWTs, it must have the secret—which means any compromised service can also *forge* valid tokens for any user.
- **The Production Fix:** **Asymmetric RSA-256 (`RS256`)**. The authentication service holds the private key to sign tokens. All other services, reverse proxies, and resource servers verify tokens using only the public key.

### Flaw 4: Naive Refresh Tokens (No Replay Detection)
- **The Problem:** Typical tutorials store a static `refresh_token` in a PostgreSQL column. When refreshed, the server either extends the expiration or returns the same token. If an attacker intercepts the token, they have permanent access until manual revocation.
- **The Production Fix:** **Token Families with Automated Invalidation**. Every refresh generates a brand new token and marks the previous token as consumed. If an already-consumed token is ever presented again (a replay attack), the system detects the anomaly and instantly wipes the entire user token family from Redis, kicking out both the victim and the attacker.

---

## 2. System Architecture & Request Lifecycle

Here is how the complete authentication lifecycle works across PostgreSQL, Redis, Spring Security, and the browser:

```mermaid
sequenceDiagram
    autonumber
    actor Client as PWA / Browser
    participant Filter as SecurityFilterChain
    participant Auth as AuthController & TokenService
    participant Redis as Redis (Token Vault)
    participant DB as PostgreSQL (app_users)

    Note over Client, DB: Step 1: User Login
    Client->>Auth: POST /api/v1/auth/login {email, password}
    Auth->>DB: Query User entity
    Auth->>Auth: Verify password against Argon2id hash
    Auth->>Redis: Create new Token Family (UUID) & store RefreshTokenHash (TTL 30d)
    Auth->>Auth: Mint RS256 JWT Access Token (15m validity)
    Auth-->>Client: Set HttpOnly Cookies (hc_access_token, hc_refresh_token)

    Note over Client, DB: Step 2: Authenticated Requests
    Client->>Filter: GET /api/v1/workouts (Cookies attached automatically)
    Filter->>Filter: CookieBearerTokenResolver extracts hc_access_token
    Filter->>Filter: NimbusJwtDecoder validates RSA signature & expiration
    Filter->>Filter: JwtPrincipalConverter transforms JWT into AuthenticatedUser
    Filter-->>Client: 200 OK (Controller receives @CurrentUser AuthenticatedUser)

    Note over Client, DB: Step 3: Token Refresh & Replay Defense
    Client->>Auth: POST /api/v1/auth/refresh (hc_refresh_token cookie)
    Auth->>Redis: Lookup token hash
    alt Token is Active and Unused
        Auth->>Redis: Mark old token as used=true, store new token in SAME family
        Auth->>Auth: Mint fresh RS256 JWT Access Token
        Auth-->>Client: Set updated HttpOnly Cookies
    else Token Was Already Used (Replay Attack Detected!)
        Auth->>Redis: PURGE ALL TOKENS IN FAMILY!
        Auth-->>Client: 401 Unauthorized + Expire Cookies
    end
```

---

## 3. Public Modulith Contracts: `@CurrentUser` & `AuthenticatedUser`

### The Architectural Intent
Under **Spring Modulith**, domain boundaries are enforced at compile time. Modules like `progression` (workout tracking) or `coach` (AI analytics) must know *who* is performing an action, but they should **never** depend on the `identity` module's database tables, password hashes, or authentication filters.

We expose two clean contracts directly in the root `com.barbellic.identity` package:

### 3.1 `AuthenticatedUser.java`
This immutable Java record represents the validated principal. It contains only identity metadata and authorities, completely decoupled from JPA entities.

```java
package com.barbellic.identity;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Immutable authenticated principal contract exposed to all application modules.
 */
public record AuthenticatedUser(
    UUID userId,
    String email,
    Set<String> roles
) {
    public Collection<? extends GrantedAuthority> authorities() {
        return roles.stream()
            .map(SimpleGrantedAuthority::new)
            .toList();
    }
}
```

### 3.2 `@CurrentUser.java`
A custom meta-annotation wrapping Spring Security's `@AuthenticationPrincipal`. Downstream controllers can inject `AuthenticatedUser` directly without needing raw Spring Security imports.

```java
package com.barbellic.identity;

import java.lang.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

/**
 * Meta-annotation for injecting the AuthenticatedUser principal into controller methods.
 * Example: public ResponseEntity<?> getWorkouts(@CurrentUser AuthenticatedUser user)
 */
@Target({ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@AuthenticationPrincipal
public @interface CurrentUser {
}
```

---

## 4. Cryptographic Configuration: Persistent RSA Keys & Argon2id

### The Architectural Intent
1. **Self-Healing Persistent Keys:** When running inside Docker containers or local development, generating in-memory keys on startup causes all active JWTs to become invalid every time the backend restarts. We write a provider that checks for PEM files on disk (`keys/`); if missing, it generates a fresh 2048-bit key pair and writes them out. Subsequent reboots load these files instantly.
2. **OWASP Argon2 Parameters:** We configure `Argon2PasswordEncoder(16, 32, 1, 65536, 3)`:
   - `saltLength = 16` bytes (prevents rainbow table attacks).
   - `hashLength = 32` bytes (256-bit hash).
   - `parallelism = 1` thread.
   - `memory = 65536` KB (64 MB of RAM per hash operation).
   - `iterations = 3` passes.

### `SecurityCryptoConfig.java`
```java
package com.barbellic.identity.internal.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.*;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
public class SecurityCryptoConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 65536, 3);
    }

    /**
     * Loads existing RSA-256 PEM keys from the filesystem, or auto-generates them on first run.
     */
    @Bean
    public RSAKey rsaKey(@Value("${barbellic.auth.jwt.keys-dir:keys}") String keysDir) throws Exception {
        Path dir = Path.of(keysDir);
        Path privateKeyPath = dir.resolve("jwt-private.pem");
        Path publicKeyPath = dir.resolve("jwt-public.pem");

        KeyPair keyPair;
        if (Files.exists(privateKeyPath) && Files.exists(publicKeyPath)) {
            keyPair = loadKeyPair(privateKeyPath, publicKeyPath);
        } else {
            keyPair = generateAndSaveKeyPair(dir, privateKeyPath, publicKeyPath);
        }

        return new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
            .privateKey((RSAPrivateKey) keyPair.getPrivate())
            .keyID("barbellic-jwt-key")
            .build();
    }

    @Bean
    public JwtEncoder jwtEncoder(RSAKey rsaKey) {
        JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(rsaKey));
        return new NimbusJwtEncoder(jwkSource);
    }

    @Bean
    public JwtDecoder jwtDecoder(RSAKey rsaKey) throws Exception {
        return NimbusJwtDecoder.withPublicKey(rsaKey.toRSAPublicKey()).build();
    }

    private KeyPair loadKeyPair(Path privateKeyPath, Path publicKeyPath) throws Exception {
        byte[] privBytes = parsePem(Files.readString(privateKeyPath));
        byte[] pubBytes = parsePem(Files.readString(publicKeyPath));

        KeyFactory kf = KeyFactory.getInstance("RSA");
        PrivateKey privateKey = kf.generatePrivate(new PKCS8EncodedKeySpec(privBytes));
        PublicKey publicKey = kf.generatePublic(new X509EncodedKeySpec(pubBytes));
        return new KeyPair(publicKey, privateKey);
    }

    private KeyPair generateAndSaveKeyPair(Path dir, Path privateKeyPath, Path publicKeyPath) throws Exception {
        Files.createDirectories(dir);
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();

        String privPem = "-----BEGIN PRIVATE KEY-----\n" +
            Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(keyPair.getPrivate().getEncoded()) +
            "\n-----END PRIVATE KEY-----\n";
        String pubPem = "-----BEGIN PUBLIC KEY-----\n" +
            Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(keyPair.getPublic().getEncoded()) +
            "\n-----END PUBLIC KEY-----\n";

        Files.writeString(privateKeyPath, privPem);
        Files.writeString(publicKeyPath, pubPem);
        return keyPair;
    }

    private byte[] parsePem(String pem) {
        String sanitized = pem.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s+", "");
        return Base64.getDecoder().decode(sanitized);
    }
}
```

---

## 5. Redis Refresh Token Families & Replay Detection

### The Architectural Intent
Why store refresh tokens in Redis instead of PostgreSQL?
1. **Performance:** Refresh checks happen on every expired access token (every 15 minutes per active client). Offloading this to an in-memory Redis Hash prevents relational database lock contention.
2. **Native TTL:** Tokens automatically evict after 30 days without scheduled cron cleanup scripts.
3. **Data Security:** We never store raw tokens. The raw token sent to the user is a cryptographically secure random base64 string; Redis stores only its **SHA-256 hash**.
4. **Token Family Sets:** All tokens in a rotation lineage share a `familyId`. If an attacker gets an old token and tries to use it, the system detects `used == true`, retrieves the `familyId`, and purges all tokens in that family simultaneously.

### 5.1 `RefreshTokenState.java`
```java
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
) implements Serializable {}
```

### 5.2 `RefreshTokenVault.java`
```java
package com.barbellic.identity.internal.repository;

import com.barbellic.identity.internal.domain.RefreshTokenState;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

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

    public void markUsed(String rawToken) {
        String tokenHash = hashToken(rawToken);
        redis.opsForHash().put("auth:token:" + tokenHash, "used", "true");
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
```

---

## 6. Token Minting & Rotation Service (`TokenService`)

### The Architectural Intent
`TokenService` orchestrates access token signing via Nimbus and refresh token lifecycle via `RefreshTokenVault`.
- Access tokens expire in **15 minutes**. They carry claims: `sub` (`userId`), `email`, and `roles`.
- When rotating, if `state.used() == true`, it immediately invokes `tokenVault.revokeFamily(state.familyId())` and throws a `SecurityException`.

### `TokenService.java`
```java
package com.barbellic.identity.internal.service;

import com.barbellic.identity.internal.repository.RefreshTokenVault;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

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

    public AuthTokens createTokenFamily(UUID userId, String email, Set<String> roles) {
        UUID familyId = UUID.randomUUID();
        String accessToken = generateAccessToken(userId, email, roles);
        String refreshToken = generateOpaqueToken();

        tokenVault.store(refreshToken, userId, familyId);
        return new AuthTokens(accessToken, refreshToken);
    }

    public AuthTokens rotateTokens(String oldRefreshToken, String email, Set<String> roles) {
        var state = tokenVault.find(oldRefreshToken);
        if (state == null) {
            throw new SecurityException("Invalid refresh token");
        }

        // Replay Attack Detection!
        if (state.used()) {
            tokenVault.revokeFamily(state.familyId());
            throw new SecurityException("Replay attack detected. Token family invalidated.");
        }

        tokenVault.markUsed(oldRefreshToken);

        String newAccessToken = generateAccessToken(state.userId(), email, roles);
        String newRefreshToken = generateOpaqueToken();
        tokenVault.store(newRefreshToken, state.userId(), state.familyId());

        return new AuthTokens(newAccessToken, newRefreshToken);
    }

    public void revokeFamily(String rawRefreshToken) {
        var state = tokenVault.find(rawRefreshToken);
        if (state != null) {
            tokenVault.revokeFamily(state.familyId());
        }
    }

    private String generateAccessToken(UUID userId, String email, Set<String> roles) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("barbellic")
            .issuedAt(now)
            .expiresAt(now.plus(15, ChronoUnit.MINUTES))
            .subject(userId.toString())
            .claim("email", email)
            .claim("roles", List.copyOf(roles))
            .build();

        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private String generateOpaqueToken() {
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }
}
```

---

## 7. Cookie Resolver & Spring Security 7 Integration

### The Architectural Intent
Spring Security's OAuth2 Resource Server expects an `Authorization: Bearer <token>` HTTP header by default. 
To achieve stateless cookie authentication without modifying core Spring Security classes:
1. We implement `BearerTokenResolver`. When a request arrives, our resolver inspects incoming cookies for `hc_access_token`. If present, it hands the token string to Spring Security. Spring Security continues its standard validation pipeline completely unaware that the token came from a cookie.
2. We implement a `Converter<Jwt, AbstractAuthenticationToken>` (`JwtPrincipalConverter`). Once the JWT's cryptographic signature is verified against our public key, this converter parses the claims and builds our public `AuthenticatedUser` record. This sets our record as the authenticated principal in the `SecurityContext`.

### 7.1 `CookieBearerTokenResolver.java`
```java
package com.barbellic.identity.internal.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.stereotype.Component;

@Component
public class CookieBearerTokenResolver implements BearerTokenResolver {

    public static final String ACCESS_TOKEN_COOKIE = "hc_access_token";

    @Override
    public String resolve(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        return Arrays.stream(request.getCookies())
            .filter(c -> ACCESS_TOKEN_COOKIE.equals(c.getName()))
            .map(Cookie::getValue)
            .findFirst()
            .orElse(null);
    }
}
```

### 7.2 `JwtPrincipalConverter.java`
```java
package com.barbellic.identity.internal.security;

import com.barbellic.identity.AuthenticatedUser;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class JwtPrincipalConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        String email = jwt.getClaimAsString("email");
        List<String> roles = jwt.getClaimAsStringList("roles");
        var user = new AuthenticatedUser(userId, email, new HashSet<>(roles != null ? roles : List.of()));
        return new UsernamePasswordAuthenticationToken(user, jwt, user.authorities());
    }
}
```

### 7.3 `SecurityConfig.java`
```java
package com.barbellic.identity.internal.config;

import com.barbellic.identity.internal.security.CookieBearerTokenResolver;
import com.barbellic.identity.internal.security.JwtPrincipalConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
        HttpSecurity http,
        CookieBearerTokenResolver cookieResolver,
        JwtPrincipalConverter principalConverter
    ) throws Exception {
        return http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/**").permitAll()
                .requestMatchers("/actuator/health").permitAll()
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .bearerTokenResolver(cookieResolver)
                .jwt(jwt -> jwt.jwtAuthenticationConverter(principalConverter))
            )
            .build();
    }
}
```

---

## 8. Cookie Factory & Authentication Controller

### The Architectural Intent
- `CookieHelper` encapsulates RFC 6265 cookie attributes. Notice the critical path distinction:
  - `hc_access_token` is scoped to `path("/")` so all API requests transmit it.
  - `hc_refresh_token` is scoped strictly to `path("/api/v1/auth")`. The browser will **never** send the refresh token to business endpoints like `/api/v1/workouts`, minimizing its exposure over the network.
  - The `secure` flag is bound to `@Value("${barbellic.auth.cookie.secure:false}")`. This allows developers to test locally over plain HTTP without HTTPS certificate warnings, while toggling to `true` in production behind Cloudflare/Nginx.
- `AuthController` validates request bodies, checks the `barbellic.auth.registration-enabled` flag (allowing self-hosters to close signups after initial account creation), hashes passwords, and manages cookie headers.

### 8.1 `CookieHelper.java`
```java
package com.barbellic.identity.internal.security;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class CookieHelper {

    public static final String ACCESS_COOKIE = "hc_access_token";
    public static final String REFRESH_COOKIE = "hc_refresh_token";

    private final boolean secureCookie;

    public CookieHelper(@Value("${barbellic.auth.cookie.secure:false}") boolean secureCookie) {
        this.secureCookie = secureCookie;
    }

    public ResponseCookie createAccessCookie(String token) {
        return ResponseCookie.from(ACCESS_COOKIE, token)
            .httpOnly(true)
            .secure(secureCookie)
            .sameSite("Lax")
            .path("/")
            .maxAge(Duration.ofMinutes(15))
            .build();
    }

    public ResponseCookie createRefreshCookie(String token) {
        return ResponseCookie.from(REFRESH_COOKIE, token)
            .httpOnly(true)
            .secure(secureCookie)
            .sameSite("Lax")
            .path("/api/v1/auth")
            .maxAge(Duration.ofDays(30))
            .build();
    }

    public ResponseCookie cleanCookie(String name, String path) {
        return ResponseCookie.from(name, "")
            .httpOnly(true)
            .secure(secureCookie)
            .sameSite("Lax")
            .path(path)
            .maxAge(0)
            .build();
    }
}
```

### 8.2 `AuthController.java`
```java
package com.barbellic.identity.internal.web;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.identity.domain.Role;
import com.barbellic.identity.domain.User;
import com.barbellic.identity.internal.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import com.barbellic.identity.internal.service.TokenService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final CookieHelper cookieHelper;
    private final boolean registrationEnabled;

    public AuthController(
        UserRepository userRepository,
        PasswordEncoder passwordEncoder,
        TokenService tokenService,
        CookieHelper cookieHelper,
        @Value("${barbellic.auth.registration-enabled:true}") boolean registrationEnabled
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.cookieHelper = cookieHelper;
        this.registrationEnabled = registrationEnabled;
    }

    public record RegisterRequest(String email, String displayName, String password) {}
    public record LoginRequest(String email, String password) {}
    public record UserResponse(String id, String email, String displayName, String role) {}

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest req, HttpServletResponse response) {
        if (!registrationEnabled) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Public registration is disabled.");
        }
        if (userRepository.existsByEmail(req.email())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Email already registered.");
        }

        var user = new User(req.email(), req.displayName(), passwordEncoder.encode(req.password()), Role.ROLE_USER);
        userRepository.save(user);

        var tokens = tokenService.createTokenFamily(user.getId(), user.getEmail(), Set.of(user.getRole().name()));
        setAuthCookies(response, tokens);

        return ResponseEntity.status(HttpStatus.CREATED)
            .body(new UserResponse(user.getId().toString(), user.getEmail(), user.getDisplayName(), user.getRole().name()));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req, HttpServletResponse response) {
        var user = userRepository.findByEmail(req.email()).orElse(null);

        if (user == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid email or password.");
        }

        var tokens = tokenService.createTokenFamily(user.getId(), user.getEmail(), Set.of(user.getRole().name()));
        setAuthCookies(response, tokens);

        return ResponseEntity.ok(
            new UserResponse(user.getId().toString(), user.getEmail(), user.getDisplayName(), user.getRole().name())
        );
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest request, HttpServletResponse response) {
        String refreshToken = extractCookie(request, CookieHelper.REFRESH_COOKIE);
        if (refreshToken == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Missing refresh token cookie.");
        }

        try {
            var state = tokenService.rotateTokens(refreshToken, "unknown", Set.of());
            setAuthCookies(response, state);
            return ResponseEntity.ok().build();
        } catch (SecurityException ex) {
            clearAuthCookies(response);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ex.getMessage());
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        String refreshToken = extractCookie(request, CookieHelper.REFRESH_COOKIE);
        if (refreshToken != null) {
            tokenService.revokeFamily(refreshToken);
        }
        clearAuthCookies(response);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<AuthenticatedUser> getCurrentUser(@CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(user);
    }

    private void setAuthCookies(HttpServletResponse response, TokenService.AuthTokens tokens) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookieHelper.createAccessCookie(tokens.accessToken()).toString());
        response.addHeader(HttpHeaders.SET_COOKIE, cookieHelper.createRefreshCookie(tokens.refreshToken()).toString());
    }

    private void clearAuthCookies(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookieHelper.cleanCookie(CookieHelper.ACCESS_COOKIE, "/").toString());
        response.addHeader(HttpHeaders.SET_COOKIE, cookieHelper.cleanCookie(CookieHelper.REFRESH_COOKIE, "/api/v1/auth").toString());
    }

    private String extractCookie(HttpServletRequest request, String name) {
        if (request.getCookies() == null) return null;
        return Arrays.stream(request.getCookies())
            .filter(c -> name.equals(c.getName()))
            .map(Cookie::getValue)
            .findFirst()
            .orElse(null);
    }
}
```

---

## 9. Verification & Testing

### 1. Register a User and Store Cookies
```bash
curl -i -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"athlete@barbellic.io","displayName":"Athlete Zero","password":"SuperSecretPassword123!"}' \
  -c cookies.txt
```
*Expected Result:* HTTP 201 Created. The file `cookies.txt` receives two `HttpOnly` cookies: `hc_access_token` and `hc_refresh_token`.

### 2. Verify Session via Protected Endpoint
```bash
curl -i -X GET http://localhost:8080/api/v1/auth/me \
  -b cookies.txt
```
*Expected Result:* HTTP 200 OK returning your `AuthenticatedUser` JSON payload without manually sending any `Authorization` header.

### 3. Rotate Tokens
```bash
curl -i -X POST http://localhost:8080/api/v1/auth/refresh \
  -b cookies.txt \
  -c cookies.txt
```
*Expected Result:* HTTP 200 OK. The old refresh token is marked used, and a fresh access token and refresh token are written to `cookies.txt`.

### 4. Trigger Replay Attack Detection
Execute the refresh request again using the *previous* refresh token value:
```bash
curl -i -X POST http://localhost:8080/api/v1/auth/refresh \
  -H "Cookie: hc_refresh_token=PREVIOUS_CONSUMED_TOKEN"
```
*Expected Result:* HTTP 401 Unauthorized (`Replay attack detected. Token family invalidated.`). Redis deletes all tokens linked to that user family immediately.
