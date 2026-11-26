package com.barbellic.identity;

import com.barbellic.TestcontainersConfiguration;
import com.barbellic.identity.internal.controller.AuthController;
import com.barbellic.identity.internal.domain.User;
import com.barbellic.identity.internal.repository.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static com.barbellic.TestCsrfSupport.spaCsrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void cleanState() {
        userRepository.deleteAll();
        Set<String> keys = redisTemplate.keys("auth:*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    @Test
    @DisplayName("POST /register: successfully registers user, hashes password with Argon2id, and sets HttpOnly cookies")
    void register_shouldCreateUserAndSetCookies() throws Exception {
        var req = new AuthController.RegisterRequest("athlete@barbellic.io", "Athlete Zero", "StrongPassword123!");

        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("athlete@barbellic.io"))
            .andExpect(jsonPath("$.displayName").value("Athlete Zero"))
            .andExpect(jsonPath("$.role").value("ROLE_USER"))
            .andExpect(cookie().exists(CookieHelper.ACCESS_COOKIE))
            .andExpect(cookie().httpOnly(CookieHelper.ACCESS_COOKIE, true))
            .andExpect(cookie().exists(CookieHelper.REFRESH_COOKIE))
            .andExpect(cookie().httpOnly(CookieHelper.REFRESH_COOKIE, true))
            .andReturn();

        User user = userRepository.findByEmail("athlete@barbellic.io").orElseThrow();
        assertThat(user.getPasswordHash()).startsWith("$argon2id$");
        assertThat(user.getRole()).isEqualTo(Role.ROLE_USER);
        assertThat(user.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("POST /register: duplicate email returns generic 400 Bad Request to prevent enumeration")
    void register_duplicateEmail_shouldReturnBadRequest() throws Exception {
        var req = new AuthController.RegisterRequest("athlete@barbellic.io", "Athlete Zero", "StrongPassword123!");

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.title").value("Registration Failed"))
            .andExpect(jsonPath("$.detail").value("Unable to complete registration."));
    }

    @Test
    @DisplayName("POST /login: valid credentials issue new cookies and token family")
    void login_withValidCredentials_shouldSetCookies() throws Exception {
        registerTestUser("athlete@barbellic.io", "Password123!");

        var loginReq = new AuthController.LoginRequest("athlete@barbellic.io", "Password123!");

        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginReq)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("athlete@barbellic.io"))
            .andExpect(cookie().exists(CookieHelper.ACCESS_COOKIE))
            .andExpect(cookie().exists(CookieHelper.REFRESH_COOKIE));
    }

    @Test
    @DisplayName("POST /login: wrong password returns 401 Unauthorized without auth cookies")
    void login_withWrongPassword_shouldReturnUnauthorized() throws Exception {
        registerTestUser("athlete@barbellic.io", "Password123!");

        var loginReq = new AuthController.LoginRequest("athlete@barbellic.io", "WrongPassword!");

        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginReq)))
            .andExpect(status().isUnauthorized())
            .andExpect(cookie().doesNotExist(CookieHelper.ACCESS_COOKIE));
    }

    @Test
    @DisplayName("POST /login: disabled user cannot log in and returns 401 Unauthorized")
    void login_disabledUser_shouldReturnUnauthorized() throws Exception {
        registerTestUser("disabled_athlete@barbellic.io", "Password123!");
        User user = userRepository.findByEmail("disabled_athlete@barbellic.io").orElseThrow();
        user.setEnabled(false);
        userRepository.save(user);

        var loginReq = new AuthController.LoginRequest("disabled_athlete@barbellic.io", "Password123!");
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginReq)))
            .andExpect(status().isUnauthorized())
            .andExpect(cookie().doesNotExist(CookieHelper.ACCESS_COOKIE));
    }

    @Test
    @DisplayName("POST /login: email is case-insensitive")
    void login_caseInsensitiveEmail_shouldSucceed() throws Exception {
        registerTestUser("mixedcase_athlete@barbellic.io", "Password123!");

        var loginReq = new AuthController.LoginRequest("MixedCase_Athlete@Barbellic.io", "Password123!");
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginReq)))
            .andExpect(status().isOk())
            .andExpect(cookie().exists(CookieHelper.ACCESS_COOKIE));
    }

    @Test
    @DisplayName("POST /refresh: valid refresh cookie successfully rotates access and refresh tokens")
    void refresh_withValidToken_shouldRotateTokens() throws Exception {
        Cookie initialRefreshCookie = registerTestUserAndGetCookie("athlete@barbellic.io", "Password123!", CookieHelper.REFRESH_COOKIE);

        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(initialRefreshCookie)
                .with(spaCsrf()))
            .andExpect(status().isOk())
            .andExpect(cookie().exists(CookieHelper.ACCESS_COOKIE))
            .andExpect(cookie().exists(CookieHelper.REFRESH_COOKIE))
            .andReturn();

        Cookie rotatedRefreshCookie = refreshResult.getResponse().getCookie(CookieHelper.REFRESH_COOKIE);
        assertThat(rotatedRefreshCookie).isNotNull();
        assertThat(rotatedRefreshCookie.getValue()).isNotEqualTo(initialRefreshCookie.getValue());
    }

    @Test
    @DisplayName("DoD: Replay attack with an already-rotated refresh token purges entire token family from Redis")
    void refresh_replayAttack_shouldRevokeEntireTokenFamily() throws Exception {
        // Step 1: Register and get Token 1
        Cookie token1 = registerTestUserAndGetCookie("athlete@barbellic.io", "Password123!", CookieHelper.REFRESH_COOKIE);

        // Step 2: Legitimate refresh: Token 1 rotated to Token 2
        MvcResult firstRefresh = mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(token1)
                .with(spaCsrf()))
            .andExpect(status().isOk())
            .andReturn();

        Cookie token2 = firstRefresh.getResponse().getCookie(CookieHelper.REFRESH_COOKIE);
        assertThat(token2).isNotNull();

        // Step 3: Attacker tries to reuse Token 1 (Replay Attack!)
        mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(token1)
                .with(spaCsrf()))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("Replay attack detected. Token family invalidated."));

        // Step 4: Proves family invalidation in Redis: Token 2 is now also revoked!
        mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(token2)
                .with(spaCsrf()))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("Invalid refresh token"));
    }

    @Test
    @DisplayName("POST /logout: revokes family and clears auth cookies with Max-Age=0")
    void logout_shouldClearCookiesAndRevokeFamily() throws Exception {
        Cookie refreshCookie = registerTestUserAndGetCookie("athlete@barbellic.io", "Password123!", CookieHelper.REFRESH_COOKIE);

        mockMvc.perform(post("/api/v1/auth/logout")
                .cookie(refreshCookie)
                .with(spaCsrf()))
            .andExpect(status().isNoContent())
            .andExpect(cookie().maxAge(CookieHelper.ACCESS_COOKIE, 0))
            .andExpect(cookie().maxAge(CookieHelper.REFRESH_COOKIE, 0));

        // Subsequent refresh attempt must fail
        mockMvc.perform(post("/api/v1/auth/refresh")
                .cookie(refreshCookie)
                .with(spaCsrf()))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /me & POST /logout: issues non-HttpOnly XSRF-TOKEN cookie, rejects missing CSRF, accepts matching SPA header, and exempts Bearer")
    void csrfProtection_issuesXsrfCookieAndRejectsMissingToken() throws Exception {
        Cookie accessCookie = registerTestUserAndGetCookie("csrf_user@barbellic.io", "Password123!", CookieHelper.ACCESS_COOKIE);

        MvcResult meResult = mockMvc.perform(get("/api/v1/auth/me").cookie(accessCookie))
            .andExpect(status().isOk())
            .andExpect(cookie().exists("XSRF-TOKEN"))
            .andExpect(cookie().httpOnly("XSRF-TOKEN", false))
            .andReturn();

        Cookie xsrfCookie = meResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrfCookie).isNotNull();

        // Missing CSRF token on cookie-authenticated mutation -> 403 ProblemDetail
        mockMvc.perform(post("/api/v1/auth/logout").cookie(accessCookie))
            .andExpect(status().isForbidden())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.status").value(403));

        // Matching XSRF-TOKEN cookie + X-XSRF-TOKEN header -> 204 No Content
        mockMvc.perform(post("/api/v1/auth/logout")
                .cookie(accessCookie, xsrfCookie)
                .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
            .andExpect(status().isNoContent());

        // Authorization: Bearer mutation without CSRF cookie/header -> 204 No Content
        Cookie bearerUserCookie = registerTestUserAndGetCookie("bearer_csrf_user@barbellic.io", "Password123!", CookieHelper.ACCESS_COOKIE);
        mockMvc.perform(post("/api/v1/auth/logout")
                .header("Authorization", "Bearer " + bearerUserCookie.getValue()))
            .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("GET /me: authenticated request with access cookie resolves AuthenticatedUser principal")
    void me_withValidAccessCookie_shouldReturnCurrentUser() throws Exception {
        Cookie accessCookie = registerTestUserAndGetCookie("athlete@barbellic.io", "Password123!", CookieHelper.ACCESS_COOKIE);

        mockMvc.perform(get("/api/v1/auth/me")
                .cookie(accessCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("athlete@barbellic.io"))
            .andExpect(jsonPath("$.role").value("ROLE_USER"))
            .andExpect(jsonPath("$.userId").isNotEmpty());
    }

    @Test
    @DisplayName("GET /me: authenticated request with Authorization Bearer header resolves AuthenticatedUser principal")
    void me_withAuthorizationHeader_shouldReturnCurrentUser() throws Exception {
        Cookie accessCookie = registerTestUserAndGetCookie("athlete_header@barbellic.io", "Password123!", CookieHelper.ACCESS_COOKIE);
        String rawToken = accessCookie.getValue();

        mockMvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + rawToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("athlete_header@barbellic.io"))
            .andExpect(jsonPath("$.role").value("ROLE_USER"))
            .andExpect(jsonPath("$.userId").isNotEmpty());
    }

    @Test
    @DisplayName("GET /me: unauthenticated request returns 401 Unauthorized with RFC 7807 ProblemDetail")
    void me_withoutCookies_shouldReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("Unauthorized"))
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.detail").value("Full authentication is required to access this resource."))
            .andExpect(jsonPath("$.path").value("/api/v1/auth/me"));
    }

    private void registerTestUser(String email, String password) throws Exception {
        var req = new AuthController.RegisterRequest(email, "Test Athlete", password);
        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated());
    }

    private Cookie registerTestUserAndGetCookie(String email, String password, String cookieName) throws Exception {
        var req = new AuthController.RegisterRequest(email, "Test Athlete", password);
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();

        Cookie cookie = res.getResponse().getCookie(cookieName);
        assertThat(cookie).as("Expected cookie " + cookieName).isNotNull();
        return cookie;
    }
}
