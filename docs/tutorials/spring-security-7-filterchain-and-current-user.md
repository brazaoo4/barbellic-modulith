# Tutorial: Spring Security 7 FilterChain, Dual-Mode Bearer Resolvers & Cross-Module @CurrentUser in Spring Boot 4

> **Context:** Barbellic Architecture Series (Epic 1.5, Story 1.5.2)  
> **Tech Stack:** Java 25 LTS, Spring Boot 4.1.2, Spring Security 7, Spring Modulith 2.1.1, Nimbus JWT  
> **Author:** Antigravity Architectural Engineering

---

## Table of Contents
1. [The Philosophy: Clean Modulith Identity](#1-the-philosophy-clean-modulith-identity)
2. [End-to-End Authentication Architecture](#2-end-to-end-authentication-architecture)
3. [Task 1: Dual-Mode `BearerTokenResolver` (Cookies + Header Fallback)](#3-task-1-dual-mode-bearertokenresolver-cookies--header-fallback)
4. [Configuring the Spring Security 7 FilterChain](#4-configuring-the-spring-security-7-filterchain)
5. [RFC 7807 Problem Details for 401 and 403](#5-rfc-7807-problem-details-for-401-and-403)
6. [Task 2: Decoupled Cross-Module Identity via `@CurrentUser`](#6-task-2-decoupled-cross-module-identity-via-currentuser)
7. [Task 3: Method-Level Authorization & Ownership Defense](#7-task-3-method-level-authorization--ownership-defense)
8. [Hands-On Verification: Slice Testing with `@WebMvcTest`](#8-hands-on-verification-slice-testing-with-webmvctest)
9. [Self-Study Exercises & Challenges](#9-self-study-exercises--challenges)

---

## 1. The Philosophy: Clean Modulith Identity

In traditional Spring monoliths, developers frequently inject Spring Security's raw `Authentication` object or call `SecurityContextHolder.getContext().getAuthentication()` all over domain services and controllers.

This pattern breaks modular encapsulation in two major ways:
1. **Tight Coupling:** Every module (`progression`, `coach`, `ingestion`) becomes tangled with Spring Security framework classes.
2. **Implicit Context:** Calling `SecurityContextHolder` deep inside domain services hides data dependencies and makes unit testing or asynchronous/virtual thread execution error-prone.

In **Barbellic**, our architecture adheres to a strict contract:
- The `identity` module owns the security infrastructure (Nimbus RSA encoder, cookie resolution, JWT validation).
- Other modules only ever see **pure domain records** exposed in `com.barbellic.identity`:
  - `AuthenticatedUser(UUID userId, String email, Role role)`
  - `@CurrentUser` (meta-annotation)
- Controllers accept `@CurrentUser AuthenticatedUser user` as a method argument and pass the `userId` explicitly down to services and repositories.

```
+-----------------------------------------------------------------------------------+
|                                  Spring Boot Monolith                             |
|                                                                                   |
|  [ identity ] (internal)                                                          |
|       |                                                                           |
|       | converts JWT to                                                           |
|       v                                                                           |
|  com.barbellic.identity.AuthenticatedUser (Public API)                            |
|       ^                                                                           |
|       | injected cleanly via @CurrentUser                                         |
|       +-----------------------+-----------------------+                           |
|       |                       |                       |                           |
|  [ progression ]         [ coach ]             [ ingestion ]                      |
|  GET /api/v1/workouts    GET /api/v1/plans     POST /api/v1/connections/hevy     |
+-----------------------------------------------------------------------------------+
```

---

## 2. End-to-End Authentication Architecture

When a client makes a request to a protected endpoint (such as `GET /api/v1/workouts`), the request passes through the following pipeline:

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Resolver as CookieBearerTokenResolver
    participant Filter as BearerTokenAuthenticationFilter
    participant Decoder as NimbusJwtDecoder (RS256)
    participant Converter as JwtPrincipalConverter
    participant Controller as ProgressionController
    participant Service as WorkoutService

    Client->>Resolver: HTTP Request (Cookie: bb_access_token OR Header: Bearer <jwt>)
    Resolver->>Resolver: Check cookie 'bb_access_token'<br/>If null, fallback to 'Authorization' header
    Resolver->>Filter: Extracted JWT string
    Filter->>Decoder: decode(jwtToken)
    Decoder-->>Filter: Validated Jwt object (claims, subject)
    Filter->>Converter: convert(jwt)
    Converter-->>Filter: UsernamePasswordAuthenticationToken(AuthenticatedUser, authorities)
    Filter->>Filter: SecurityContextHolder.getContext().setAuthentication(auth)
    Filter->>Controller: invoke endpoint(@CurrentUser AuthenticatedUser user)
    Note over Controller: Spring resolves @CurrentUser<br/>into AuthenticatedUser record
    Controller->>Service: getWorkoutsForUser(user.userId())
    Note over Service: Database query scopes by user.userId()<br/>(Defense-in-depth!)
    Service-->>Client: 200 OK (User's Workouts)
```

---

## 3. Task 1: Dual-Mode `BearerTokenResolver` (Cookies + Header Fallback)

### The Problem
By default, Spring Security's `oauth2ResourceServer()` uses `DefaultBearerTokenResolver`, which exclusively searches for the HTTP header:
```http
Authorization: Bearer <token>
```

However, Barbellic uses `HttpOnly; SameSite=Lax` cookies (`bb_access_token`) for modern web browsers (Next.js PWA) to protect tokens against Cross-Site Scripting (XSS).

At the same time, native mobile apps, automated scripts (curl), integration tests, and external API integrations often pass bearer tokens via HTTP headers. If our resolver only inspects cookies, mobile and curl clients will be rejected with `401 Unauthorized`.

### The Solution: Dual-Mode Resolver
We implement Spring Security's `BearerTokenResolver` interface. We check the cookie first; if no token is found in the cookies, we delegate to an instance of `DefaultBearerTokenResolver`:

```java
package com.barbellic.identity.internal.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Component
public class CookieBearerTokenResolver implements BearerTokenResolver {

    public static final String ACCESS_TOKEN_COOKIE = "bb_access_token";
    private final DefaultBearerTokenResolver defaultResolver = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        // 1. Check for the HttpOnly access token cookie first
        if (request.getCookies() != null) {
            String cookieToken = Arrays.stream(request.getCookies())
                .filter(c -> ACCESS_TOKEN_COOKIE.equals(c.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);

            if (cookieToken != null && !cookieToken.isBlank()) {
                return cookieToken;
            }
        }

        // 2. Fall back to standard 'Authorization: Bearer <token>' header
        return defaultResolver.resolve(request);
    }
}
```

### Why this works:
1. **Zero Configuration for Browsers:** The Next.js frontend sends requests with `credentials: 'include'`. The browser automatically attaches `bb_access_token`.
2. **Seamless for API Clients:** Tools like `curl -H "Authorization: Bearer ..."` or Postman continue to function without requiring cookie simulation.

---

## 4. Configuring the Spring Security 7 FilterChain

Spring Security 7 uses the modern **Lambda DSL**. Let's review how each piece fits together in `SecurityConfig`:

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
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

@Configuration
@EnableMethodSecurity // Enables @PreAuthorize and @PostAuthorize
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
        HttpSecurity http,
        CookieBearerTokenResolver cookieResolver,
        JwtPrincipalConverter principalConverter,
        AuthenticationEntryPoint authenticationEntryPoint,
        AccessDeniedHandler accessDeniedHandler
    ) throws Exception {
        return http
            // 1. Stateless REST APIs using JWT do not need session-based CSRF protection
            .csrf(AbstractHttpConfigurer::disable)

            // 2. Tell Spring Security never to create an HttpSession
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

            // 3. Define URL-level access rules
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/**").permitAll()
                .requestMatchers("/actuator/health").permitAll()
                .anyRequest().authenticated()
            )

            // 4. Configure OAuth2 Resource Server with our custom resolver & converter
            .oauth2ResourceServer(oauth2 -> oauth2
                .bearerTokenResolver(cookieResolver)
                .jwt(jwt -> jwt.jwtAuthenticationConverter(principalConverter))
                .authenticationEntryPoint(authenticationEntryPoint)
                .accessDeniedHandler(accessDeniedHandler)
            )

            .build();
    }
}
```

### Why is CSRF disabled?
CSRF attacks trick a victim's browser into submitting an unauthorized request using an ambient authenticated session (such as session cookies).
In our setup:
1. State-changing requests (`POST /api/v1/workouts`) require authentication.
2. The `bb_access_token` cookie is minted with `SameSite=Lax`. Browsers will **not** send `Lax` cookies on cross-site `POST`/`PUT`/`DELETE` requests.
3. For pure stateless token-based architectures, disabling Spring's `csrf()` avoids maintaining in-memory or cookie-based CSRF tokens for every non-idempotent request.

---

## 5. RFC 7807 Problem Details for 401 and 403

When a request is unauthenticated or unauthorized, Spring Security's default response is either an empty body or an ugly HTML error page. Modern REST APIs should always return structured RFC 7807 (`application/problem+json`).

### Custom AuthenticationEntryPoint (401 Unauthorized)
Triggered when an unauthenticated user attempts to access a protected route, or when the JWT signature/expiration check fails:

```java
package com.barbellic.identity.internal.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;

@Component
public class CustomAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public CustomAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(
        HttpServletRequest request,
        HttpServletResponse response,
        AuthenticationException authException
    ) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.UNAUTHORIZED,
            "Full authentication is required to access this resource."
        );
        problem.setTitle("Unauthorized");
        problem.setType(URI.create("https://barbellic.com/errors/unauthorized"));
        problem.setProperty("path", request.getRequestURI());

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
```

### Custom AccessDeniedHandler (403 Forbidden)
Triggered when a valid authenticated user attempts an operation they lack roles/permissions for (e.g. regular user accessing an admin endpoint):

```java
package com.barbellic.identity.internal.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;

@Component
public class CustomAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public CustomAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(
        HttpServletRequest request,
        HttpServletResponse response,
        AccessDeniedException accessDeniedException
    ) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
            HttpStatus.FORBIDDEN,
            "You do not have permission to access this resource."
        );
        problem.setTitle("Forbidden");
        problem.setType(URI.create("https://barbellic.com/errors/forbidden"));
        problem.setProperty("path", request.getRequestURI());

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
```

---

## 6. Task 2: Decoupled Cross-Module Identity via `@CurrentUser`

### The Meta-Annotation
In `com.barbellic.identity`, we define `@CurrentUser`:

```java
package com.barbellic.identity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@AuthenticationPrincipal
public @interface CurrentUser {
}
```

### How Spring Resolves It
1. Spring MVC's `AuthenticationPrincipalArgumentResolver` detects the `@AuthenticationPrincipal` annotation (or meta-annotation) on the method parameter.
2. It fetches `SecurityContextHolder.getContext().getAuthentication().getPrincipal()`.
3. In `JwtPrincipalConverter.java`, we set:
   ```java
   var user = new AuthenticatedUser(userId, email, role);
   return new UsernamePasswordAuthenticationToken(user, jwt, user.authorities());
   ```
4. The principal is an instance of `AuthenticatedUser`. Spring injects it directly into the parameter!

### Using It in Other Modules (e.g. `progression` or `coach`)
Notice how clean this controller in `progression` looks. It has **zero dependencies** on Spring Security!

```java
package com.barbellic.progression.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/workouts")
public class WorkoutController {

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getCurrentUserSummary(
        @CurrentUser AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(Map.of(
            "userId", currentUser.userId(),
            "email", currentUser.email(),
            "role", currentUser.role().name()
        ));
    }
}
```

---

## 7. Task 3: Method-Level Authorization & Ownership Defense

### Role-Based Checks
When an endpoint is restricted to administrators, use `@PreAuthorize("hasRole('ADMIN')")`:

```java
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<UserResponse>> listAllUsers() {
        // Only accessible if AuthenticatedUser.authorities() contains 'ROLE_ADMIN'
        return ResponseEntity.ok(...);
    }
}
```

### Ownership Checks (Preventing Insecure Direct Object References - IDOR)
Suppose User A attempts to access `DELETE /api/v1/workouts/{workoutId}` or `GET /api/v1/users/{userId}/stats`. How do we prevent User A from tampering with User B's data?

There are two layers of defense:

#### Layer 1: Method Security with Spring Expression Language (SpEL)
When an endpoint includes `userId` in the path:

```java
@GetMapping("/api/v1/users/{userId}/stats")
@PreAuthorize("hasRole('ADMIN') or #userId == principal.userId")
public ResponseEntity<StatsResponse> getStats(@PathVariable UUID userId) {
    return ResponseEntity.ok(statsService.getStatsForUser(userId));
}
```
*Note: In SpEL, `principal` refers to the `AuthenticatedUser` object stored in the authentication token.*

#### Layer 2: Scoped Database Queries (Defense-in-Depth)
**Critical Rule:** Never rely exclusively on SpEL annotations for entity queries. Always include `userId` in your SQL / JPA / Mongo queries:

```java
// BAD: Vulnerable if someone forgets @PreAuthorize!
Optional<Workout> findById(UUID id);

// GOOD: Impossible for User A to fetch User B's workout, even with a leaked UUID
Optional<Workout> findByIdAndUserId(UUID id, UUID userId);
```

If User A requests workout `123` belonging to User B, `findByIdAndUserId(123, userA_Id)` returns `Optional.empty()`, cleanly yielding a `404 Not Found` without leaking whether workout `123` even exists.

---

## 8. Hands-On Verification: Slice Testing with `@WebMvcTest`

To test controllers, `@CurrentUser` injection, and 401/403 authorization rules, you do **not** need a running PostgreSQL, MongoDB, or Redis instance. You can use `@WebMvcTest` with `@WithMockUser` or a custom test annotation.

### Sample Test: Verifying Protected Endpoints & `@CurrentUser`

```java
package com.barbellic.identity;

import com.barbellic.identity.internal.config.SecurityConfig;
import com.barbellic.identity.internal.security.CookieBearerTokenResolver;
import com.barbellic.identity.internal.security.JwtPrincipalConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SampleProtectedController.class)
@Import({SecurityConfig.class, CookieBearerTokenResolver.class, JwtPrincipalConverter.class})
class SecurityFilterChainTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder; // Mock Nimbus decoder for slice testing

    @Test
    @DisplayName("Unauthenticated request to protected endpoint returns 401 Unauthorized")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/protected/ping"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Admin endpoint returns 403 Forbidden for regular user")
    @WithMockUser(roles = "USER")
    void shouldReturn403WhenNonAdminAccessesAdminRoute() throws Exception {
        mockMvc.perform(get("/api/v1/protected/admin-only"))
            .andExpect(status().isForbidden());
    }
}
```

---

## 9. Self-Study Exercises & Challenges

To build mastery of Spring Security 7 and Modulith architecture, try completing these challenges on your own:

1. **Exercise 1: Dual-Mode Resolver Check**  
   Inspect [`CookieBearerTokenResolver.java`](file:///C:/projects/barbellic/backend/src/main/java/com/barbellic/identity/internal/security/CookieBearerTokenResolver.java). Add the `DefaultBearerTokenResolver` fallback. Test it with both a cookie and an `Authorization: Bearer` header.

2. **Exercise 2: Problem Details Handlers**  
   Create `CustomAuthenticationEntryPoint` and `CustomAccessDeniedHandler`. Register them on `oauth2ResourceServer()` in [`SecurityConfig.java`](file:///C:/projects/barbellic/backend/src/main/java/com/barbellic/identity/internal/config/SecurityConfig.java). Verify that hitting an unauthorized route produces `application/problem+json` with a clear explanation.

3. **Exercise 3: Test `@CurrentUser` in Another Module**  
   Create a lightweight controller in the `progression` module (e.g. `ProgressionMeController` with `GET /api/v1/progression/me`). Inject `@CurrentUser AuthenticatedUser user` and return `user.userId()`. Verify that Spring Modulith's `ApplicationModules.of(BarbellicApplication.class).verify()` passes without architectural cycle errors!
