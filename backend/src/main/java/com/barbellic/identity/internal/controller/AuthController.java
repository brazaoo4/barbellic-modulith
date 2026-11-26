package com.barbellic.identity.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.identity.Role;
import com.barbellic.identity.internal.domain.User;
import com.barbellic.identity.internal.repository.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import com.barbellic.identity.internal.service.TokenService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final CookieHelper cookieHelper;
    private final boolean registrationEnabled;
    private final String dummyPasswordHash;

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
        this.dummyPasswordHash = passwordEncoder.encode("dummy-timing-defense-secret");
    }

    public record RegisterRequest(String email, String displayName, String password) {}
    public record LoginRequest(String email, String password) {}
    public record UserResponse(String id, String email, String displayName, String role) {}

    @PostMapping("/register")
    public ResponseEntity<?> register(
        @RequestBody RegisterRequest req,
        HttpServletRequest request,
        HttpServletResponse res
    ) {
        if (!registrationEnabled) {
            return problem(
                HttpStatus.FORBIDDEN,
                "registration-disabled",
                "Registration Disabled",
                "Public registration is disabled.",
                request
            );
        }

        String normalizedEmail = req.email() != null ? req.email().trim().toLowerCase(Locale.ROOT) : "";
        if (normalizedEmail.isBlank()
            || req.displayName() == null || req.displayName().isBlank()
            || req.password() == null || req.password().isBlank()
            || userRepository.existsByEmail(normalizedEmail)) {
            return problem(
                HttpStatus.BAD_REQUEST,
                "registration-failed",
                "Registration Failed",
                "Unable to complete registration.",
                request
            );
        }

        var user = new User(normalizedEmail, req.displayName(), passwordEncoder.encode(req.password()), Role.ROLE_USER);
        userRepository.save(user);

        var tokens = tokenService.createTokenFamily(user.getId(), user.getEmail(), user.getRole());
        setAuthCookies(res, tokens);

        return ResponseEntity.status(HttpStatus.CREATED)
            .body(new UserResponse(user.getId().toString(), user.getEmail(), user.getDisplayName(), user.getRole().name()));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
        @RequestBody LoginRequest req,
        HttpServletRequest request,
        HttpServletResponse response
    ) {
        String normalizedEmail = req.email() != null ? req.email().trim().toLowerCase(Locale.ROOT) : "";
        var user = userRepository.findByEmail(normalizedEmail).orElse(null);

        String targetHash = (user != null) ? user.getPasswordHash() : dummyPasswordHash;
        String rawPassword = req.password() != null ? req.password() : "";
        boolean passwordMatches = passwordEncoder.matches(rawPassword, targetHash);

        if (req.password() == null || user == null || !passwordMatches || !user.isEnabled()) {
            return problem(
                HttpStatus.UNAUTHORIZED,
                "unauthorized",
                "Unauthorized",
                "Invalid email or password",
                request
            );
        }

        var tokens = tokenService.createTokenFamily(user.getId(), user.getEmail(), user.getRole());
        setAuthCookies(response, tokens);

        return ResponseEntity.ok(
            new UserResponse(user.getId().toString(), user.getEmail(), user.getDisplayName(), user.getRole().name())
        );
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest req, HttpServletResponse res) {
        String refreshToken = extractCookie(req, CookieHelper.REFRESH_COOKIE);
        if (refreshToken == null) {
            return problem(
                HttpStatus.UNAUTHORIZED,
                "unauthorized",
                "Unauthorized",
                "Missing refresh token cookie",
                req
            );
        }

        try {
            var tokens = tokenService.rotateTokens(refreshToken, userId ->
                userRepository.findById(userId).orElse(null)
            );
            setAuthCookies(res, tokens);
            return ResponseEntity.ok().build();
        } catch (SecurityException ex) {
            clearAuthCookies(res);
            return problem(
                HttpStatus.UNAUTHORIZED,
                "unauthorized",
                "Unauthorized",
                ex.getMessage(),
                req
            );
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

    private ResponseEntity<ProblemDetail> problem(
        HttpStatus status,
        String slug,
        String title,
        String detail,
        HttpServletRequest request
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create("https://barbellic.com/errors/" + slug));
        problem.setProperty("path", request.getRequestURI());
        return ResponseEntity.status(status)
            .contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .body(problem);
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
