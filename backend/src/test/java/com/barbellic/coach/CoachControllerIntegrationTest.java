package com.barbellic.coach;

import com.barbellic.TestcontainersConfiguration;
import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import com.barbellic.coach.internal.domain.AiCoachSettingsDocument;
import com.barbellic.coach.internal.dto.CreateContextNoteRequest;
import com.barbellic.coach.internal.dto.UpdateAdminCoachSettingsRequest;
import com.barbellic.coach.internal.repository.AiCoachSettingsRepository;
import com.barbellic.coach.internal.repository.AiCoachingReportRepository;
import com.barbellic.coach.internal.repository.AthleteContextRepository;
import com.barbellic.identity.Role;
import com.barbellic.identity.internal.controller.AuthController;
import com.barbellic.identity.internal.domain.User;
import com.barbellic.identity.internal.repository.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import com.barbellic.progression.event.AcwrZone;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static com.barbellic.TestCsrfSupport.spaCsrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CoachControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private AiCoachingReportRepository reportRepository;
    @Autowired
    private AiCoachSettingsRepository settingsRepository;
    @Autowired
    private AthleteContextRepository contextRepository;

    @BeforeEach
    void cleanState() {
        reportRepository.deleteAll();
        settingsRepository.deleteAll();
        contextRepository.deleteAll();
        userRepository.deleteAll();
    }

    private Cookie registerStandardUser(String email) throws Exception {
        var req = new AuthController.RegisterRequest(email, "Athlete User", "Password123!");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        return res.getResponse().getCookie(CookieHelper.ACCESS_COOKIE);
    }

    private Cookie loginAsAdmin(String email) throws Exception {
        userRepository.save(new User(email, "Admin User", passwordEncoder.encode("AdminPass123!"), Role.ROLE_ADMIN));
        var req = new AuthController.LoginRequest(email, "AdminPass123!");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isOk())
            .andReturn();
        return res.getResponse().getCookie(CookieHelper.ACCESS_COOKIE);
    }

    @Test
    @DisplayName("GET /api/v1/coach/context requires authentication (401)")
    void unauthenticatedRequest_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/coach/context"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /workouts/{id}/prompt-pack returns 404 when accessed by another user")
    void getPromptPack_crossTenant_returns404() throws Exception {
        Cookie cookieA = registerStandardUser("athlete_a@barbellic.io");
        Cookie cookieB = registerStandardUser("athlete_b@barbellic.io");
        UUID userAId = userRepository.findByEmail("athlete_a@barbellic.io").orElseThrow().getId();
        UUID workoutId = UUID.randomUUID();

        reportRepository.save(AiCoachingReportDocument.createOrReplace(
            null, userAId, workoutId, "hevy_1", Instant.now().minusSeconds(3600),
            AiProviderType.PROMPT_PACK_ONLY, false, null, null,
            "## System Instructions\n...", 42,
            new AiCoachingReportDocument.WorkoutMetricsSnapshot(5000.0, AcwrZone.SWEET_SPOT, 1.0, List.of(), List.of()),
            Instant.now()
        ));

        mockMvc.perform(get("/api/v1/coach/workouts/{workoutId}/prompt-pack", workoutId).cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.estimatedTokens").value(42));

        mockMvc.perform(get("/api/v1/coach/workouts/{workoutId}/prompt-pack", workoutId).cookie(cookieB))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("/api/v1/admin/coach/settings forbids ROLE_USER (403) and lets ROLE_ADMIN update & reset app key live")
    void adminSettings_enforcesRoleAdminAndHotSwapsAppConfig() throws Exception {
        Cookie userCookie = registerStandardUser("regular@barbellic.io");
        Cookie adminCookie = loginAsAdmin("admin@barbellic.io");

        // Regular athlete cannot view or mutate global AI settings
        mockMvc.perform(get("/api/v1/admin/coach/settings").cookie(userCookie))
            .andExpect(status().isForbidden());

        var putReq = new UpdateAdminCoachSettingsRequest(AiProviderType.GROQ, "llama-3.3-70b-versatile", "gsk_live_secret");
        mockMvc.perform(put("/api/v1/admin/coach/settings")
                .cookie(userCookie)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(putReq)))
            .andExpect(status().isForbidden());

        // Admin overrides app-level AI key via UI endpoint
        mockMvc.perform(put("/api/v1/admin/coach/settings")
                .cookie(adminCookie)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(putReq)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.provider").value("GROQ"))
            .andExpect(jsonPath("$.hasApiKey").value(true))
            .andExpect(jsonPath("$.source").value("ADMIN_UI_OVERRIDE"))
            .andExpect(jsonPath("$.apiKey").doesNotExist());

        var stored = settingsRepository.findById(AiCoachSettingsDocument.GLOBAL_ID).orElseThrow();
        assertThat(stored.encryptedApiKey()).isNotNull().doesNotContain("gsk_live_secret");

        // Model-only update preserves existing encrypted key
        var modelOnlyReq = new UpdateAdminCoachSettingsRequest(AiProviderType.GROQ, "mixtral-8x7b-32768", null);
        mockMvc.perform(put("/api/v1/admin/coach/settings")
                .cookie(adminCookie)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(modelOnlyReq)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.modelName").value("mixtral-8x7b-32768"))
            .andExpect(jsonPath("$.hasApiKey").value(true));

        // Regular users immediately see AI enabled via status endpoint without seeing keys
        mockMvc.perform(get("/api/v1/coach/status").cookie(userCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.provider").value("GROQ"))
            .andExpect(jsonPath("$.aiEnabled").value(true))
            .andExpect(jsonPath("$.modelName").value("mixtral-8x7b-32768"));

        // Admin resets override back to .env defaults
        mockMvc.perform(delete("/api/v1/admin/coach/settings").cookie(adminCookie).with(spaCsrf()))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/admin/coach/settings").cookie(adminCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.source").value("ENV_DEFAULT"));
    }

    @Test
    @DisplayName("POST /api/v1/coach/context persists PWA note, requires CSRF for cookie auth, and exempts Bearer auth")
    void createContextNote_returns201AndEnforcesCsrfOnlyForCookieAuth() throws Exception {
        Cookie cookieA = registerStandardUser("notes_user@barbellic.io");
        var req = new CreateContextNoteRequest("Slept 5h, right shoulder feels sore", null);

        // Cookie auth without CSRF -> 403 ProblemDetail
        mockMvc.perform(post("/api/v1/coach/context")
                .cookie(cookieA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isForbidden())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        // Cookie auth with CSRF -> 201
        mockMvc.perform(post("/api/v1/coach/context")
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.extractedSleepHours").value(5.0))
            .andExpect(jsonPath("$.painLocations[0]").value("shoulder"));

        // Authorization: Bearer auth without CSRF -> 201
        mockMvc.perform(post("/api/v1/coach/context")
                .header("Authorization", "Bearer " + cookieA.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("POST /workouts/{id}/review returns 409 when AI is off and 404 cross-tenant")
    void generateReview_enforcesAiEnabledAndTenantIsolation() throws Exception {
        Cookie cookieA = registerStandardUser("review_a@barbellic.io");
        Cookie cookieB = registerStandardUser("review_b@barbellic.io");
        UUID userAId = userRepository.findByEmail("review_a@barbellic.io").orElseThrow().getId();
        UUID workoutId = UUID.randomUUID();

        reportRepository.save(AiCoachingReportDocument.createOrReplace(
            null, userAId, workoutId, "hevy_rev_1", Instant.now().minusSeconds(3600),
            AiProviderType.PROMPT_PACK_ONLY, false, null, null,
            "## System Instructions\n...", 42,
            new AiCoachingReportDocument.WorkoutMetricsSnapshot(5000.0, AcwrZone.SWEET_SPOT, 1.0, List.of(), List.of()),
            Instant.now()
        ));

        mockMvc.perform(post("/api/v1/coach/workouts/{workoutId}/review", workoutId)
                .cookie(cookieA)
                .with(spaCsrf()))
            .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/coach/workouts/{workoutId}/review", workoutId)
                .cookie(cookieB)
                .with(spaCsrf()))
            .andExpect(status().isNotFound());
    }
}
