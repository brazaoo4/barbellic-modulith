package com.barbellic;

import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Arrays;
import java.util.UUID;

public final class TestCsrfSupport {

    private static final String XSRF_COOKIE_NAME = "XSRF-TOKEN";
    private static final String XSRF_HEADER_NAME = "X-XSRF-TOKEN";

    private TestCsrfSupport() {
    }

    public static RequestPostProcessor spaCsrf() {
        return request -> {
            String token = UUID.randomUUID().toString();
            Cookie xsrfCookie = new Cookie(XSRF_COOKIE_NAME, token);
            xsrfCookie.setPath("/");

            Cookie[] existing = request.getCookies();
            if (existing == null || existing.length == 0) {
                request.setCookies(xsrfCookie);
            } else {
                Cookie[] merged = Arrays.copyOf(existing, existing.length + 1);
                merged[existing.length] = xsrfCookie;
                request.setCookies(merged);
            }
            request.addHeader(XSRF_HEADER_NAME, token);
            return request;
        };
    }
}
