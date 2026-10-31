package com.barbellic.identity.internal.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class CookieHelper {

    public static final String ACCESS_COOKIE = "bb_access_token";
    public static final String REFRESH_COOKIE = "bb_refresh_token";

    private final boolean secureCookie;

    public CookieHelper(@Value("${barbellic.auth.cookie.secure}") boolean secureCookie) {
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
