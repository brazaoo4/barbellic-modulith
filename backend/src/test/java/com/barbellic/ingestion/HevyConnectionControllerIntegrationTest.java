package com.barbellic.ingestion;

import com.barbellic.identity.internal.controller.AuthController;
import com.barbellic.identity.internal.repository.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import com.barbellic.ingestion.internal.client.HevyWorkoutsResponse;
import com.barbellic.ingestion.internal.client.ResilientHevyClient;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.provider.PlaywrightRecaptchaProvider;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.security.AesGcmTokenEncryptor;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HevyConnectionControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private HevyConnectionRepository hevyConnectionRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private AesGcmTokenEncryptor encryptor;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ResilientHevyClient resilientHevyClient;

    @MockitoBean
    private PlaywrightRecaptchaProvider playwrightRecaptchaProvider;

    @BeforeEach
    void cleanState() {
        hevyConnectionRepository.deleteAll();
        userRepository.deleteAll();
        Set<String> keys = redisTemplate.keys("auth:*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    private Cookie registerAndGetCookie(String email) throws Exception {
        var reg = new AuthController.RegisterRequest(email, "Athlete Test", "Password123!");
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(reg)))
            .andExpect(status().isCreated())
            .andReturn();
        return result.getResponse().getCookie(CookieHelper.ACCESS_COOKIE);
    }

    @Test
    @DisplayName("GET /status: requires authentication (returns 401 when no cookie is sent)")
    void getStatus_unauthenticated_shouldReturn401() throws Exception {
        mockMvc.perform(get("/api/v1/connections/hevy/status"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /status: returns DISCONNECTED when authenticated user has no connection")
    void getStatus_authenticated_noConnection_shouldReturnDisconnected() throws Exception {
        Cookie authCookie = registerAndGetCookie("status_user@barbellic.io");

        mockMvc.perform(get("/api/v1/connections/hevy/status").cookie(authCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DISCONNECTED"));
    }

    @Test
    @DisplayName("POST /sync: performs on-demand sync for connected user and returns 200 OK")
    void syncWorkouts_connectedUser_shouldReturn200AndSyncResult() throws Exception {
        Cookie authCookie = registerAndGetCookie("sync_user@barbellic.io");
        UUID userId = userRepository.findByEmail("sync_user@barbellic.io").orElseThrow().getId();

        // Setup connection in DB
        HevyConnection connection = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "hevy_u1");
        hevyConnectionRepository.save(connection);

        // Store encrypted token in Redis
        String encrypted = encryptor.encrypt("mock_hevy_token");
        redisTemplate.opsForValue().set("auth:hevy:token:" + userId, encrypted);

        // Mock resilient client
        var set = new HevyWorkoutsResponse.HevySet("Bench Press", 0, 100.0, 5, 9.0);
        var workout = new HevyWorkoutsResponse.HevyWorkout("w1", "Chest Day", "2026-10-30T10:00:00Z", null, List.of(set));
        when(resilientHevyClient.fetchWorkouts(eq(userId), eq("mock_hevy_token"), eq(AuthType.OAUTH_CREDENTIALS), any()))
            .thenReturn(new HevyWorkoutsResponse(1, 1, List.of(workout)));

        mockMvc.perform(post("/api/v1/connections/hevy/sync").cookie(authCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SYNCED"))
            .andExpect(jsonPath("$.workoutsSynced").value(1))
            .andExpect(jsonPath("$.lastSyncedAt").exists());

        HevyConnection updated = hevyConnectionRepository.findByUserId(userId).orElseThrow();
        assertThat(updated.getLastSyncedAt()).isNotNull();
    }

    @Test
    @DisplayName("DELETE: unlinks Hevy account, removes Redis token and sets status to DISCONNECTED")
    void unlinkAccount_shouldRemoveRedisTokenAndDisconnect() throws Exception {
        Cookie authCookie = registerAndGetCookie("unlink_user@barbellic.io");
        UUID userId = userRepository.findByEmail("unlink_user@barbellic.io").orElseThrow().getId();

        HevyConnection connection = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "hevy_u1");
        hevyConnectionRepository.save(connection);
        redisTemplate.opsForValue().set("auth:hevy:token:" + userId, "encrypted_token");
        redisTemplate.opsForValue().set("auth:hevy:refresh:" + userId, "encrypted_refresh");

        mockMvc.perform(delete("/api/v1/connections/hevy").cookie(authCookie))
            .andExpect(status().isNoContent());

        assertThat(redisTemplate.hasKey("auth:hevy:token:" + userId)).isFalse();
        assertThat(redisTemplate.hasKey("auth:hevy:refresh:" + userId)).isFalse();
        HevyConnection updated = hevyConnectionRepository.findByUserId(userId).orElseThrow();
        assertThat(updated.getConnectionStatus()).isEqualTo(ConnectionStatus.DISCONNECTED);
    }
}
