package com.barbellic;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import com.barbellic.coach.internal.domain.AthleteContextDocument;
import com.barbellic.coach.internal.domain.AthleteContextExtractor;
import com.barbellic.coach.internal.repository.AiCoachingReportRepository;
import com.barbellic.coach.internal.repository.AthleteContextRepository;
import com.barbellic.identity.internal.controller.AuthController;
import com.barbellic.identity.internal.repository.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import com.barbellic.ingestion.event.SetType;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.domain.HevyWorkoutSyncData;
import com.barbellic.ingestion.internal.domain.HevyWorkoutSyncDataId;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.repository.HevyWorkoutSyncDataRepository;
import com.barbellic.progression.event.AcwrZone;
import com.barbellic.progression.internal.domain.BodyMeasurement;
import com.barbellic.progression.internal.domain.ExerciseTemplate;
import com.barbellic.progression.internal.domain.Workout;
import com.barbellic.progression.internal.domain.WorkoutSet;
import com.barbellic.progression.internal.repository.BodyMeasurementRepository;
import com.barbellic.progression.internal.repository.ExerciseProgressionStateRepository;
import com.barbellic.progression.internal.repository.ExerciseTemplateRepository;
import com.barbellic.progression.internal.repository.WorkoutAnomalyOverrideRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
import com.barbellic.shared.event.ReplyChannel;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.barbellic.TestCsrfSupport.spaCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountDataResetIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private HevyConnectionRepository hevyConnectionRepository;
    @Autowired private HevyWorkoutSyncDataRepository syncDataRepository;
    @Autowired private WorkoutRepository workoutRepository;
    @Autowired private ExerciseTemplateRepository templateRepository;
    @Autowired private ExerciseProgressionStateRepository stateRepository;
    @Autowired private WorkoutAnomalyOverrideRepository overrideRepository;
    @Autowired private BodyMeasurementRepository bodyMeasurementRepository;
    @Autowired private AiCoachingReportRepository reportRepository;
    @Autowired private AthleteContextRepository contextRepository;

    @BeforeEach
    void clean() {
        reportRepository.deleteAll();
        contextRepository.deleteAll();
        syncDataRepository.deleteAll();
        hevyConnectionRepository.deleteAll();
        bodyMeasurementRepository.deleteAll();
        overrideRepository.deleteAll();
        stateRepository.deleteAll();
        workoutRepository.deleteAll();
        templateRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("DELETE /api/v1/account/training-data clears only current user's synced data across Postgres and Mongo while preserving Hevy link and other tenants")
    void clearTrainingData_resetsCurrentUserAcrossModulesAndIsolatesOtherTenants() throws Exception {
        var userA = register("reset-a@barbellic.io");
        var userB = register("reset-b@barbellic.io");

        seedUserData(userA.id(), "hevy-a-1");
        seedUserData(userB.id(), "hevy-b-1");

        // 1) Default reset (includePersonalLogs=false): keeps body measurements & recovery notes
        mockMvc.perform(delete("/api/v1/account/training-data")
                .cookie(userA.cookie())
                .with(spaCsrf()))
            .andExpect(status().isNoContent());

        assertThat(workoutRepository.findByUserIdAndHevyWorkoutId(userA.id(), "hevy-a-1")).isEmpty();
        assertThat(syncDataRepository.findById(new HevyWorkoutSyncDataId(userA.id(), "hevy-a-1"))).isEmpty();
        var connA = hevyConnectionRepository.findByUserId(userA.id()).orElseThrow();
        assertThat(connA.getConnectionStatus()).isEqualTo(ConnectionStatus.CONNECTED);
        assertThat(connA.getLastSyncedAt()).isNull();
        assertThat(reportRepository.findByUserIdAndGeneratedAtGreaterThanEqualOrderByGeneratedAtDesc(userA.id(), Instant.EPOCH)).isEmpty();
        assertThat(bodyMeasurementRepository.findByUserIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(userA.id(), Instant.EPOCH)).hasSize(1);
        assertThat(contextRepository.findByUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(userA.id(), Instant.EPOCH)).hasSize(1);

        // Tenant B must be completely untouched
        assertThat(workoutRepository.findByUserIdAndHevyWorkoutId(userB.id(), "hevy-b-1")).isPresent();
        assertThat(reportRepository.findByUserIdAndGeneratedAtGreaterThanEqualOrderByGeneratedAtDesc(userB.id(), Instant.EPOCH)).hasSize(1);

        // 2) Full reset (includePersonalLogs=true): also deletes body measurements & recovery notes
        mockMvc.perform(delete("/api/v1/account/training-data")
                .param("includePersonalLogs", "true")
                .cookie(userA.cookie())
                .with(spaCsrf()))
            .andExpect(status().isNoContent());

        assertThat(bodyMeasurementRepository.findByUserIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(userA.id(), Instant.EPOCH)).isEmpty();
        assertThat(contextRepository.findByUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(userA.id(), Instant.EPOCH)).isEmpty();
        assertThat(bodyMeasurementRepository.findByUserIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(userB.id(), Instant.EPOCH)).hasSize(1);
    }

    private record Registered(UUID id, Cookie cookie) {}

    private Registered register(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AuthController.RegisterRequest(email, "Lifter", "StrongPass123!"))))
            .andExpect(status().isCreated())
            .andReturn();
        var body = objectMapper.readValue(res.getResponse().getContentAsString(), AuthController.UserResponse.class);
        Cookie cookie = res.getResponse().getCookie(CookieHelper.ACCESS_COOKIE);
        return new Registered(UUID.fromString(body.id()), cookie);
    }

    private void seedUserData(UUID userId, String hevyWorkoutId) {
        Instant now = Instant.now();
        HevyConnection conn = new HevyConnection(userId, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "hevy-" + userId);
        conn.setLastSyncedAt(now);
        hevyConnectionRepository.save(conn);
        syncDataRepository.save(new HevyWorkoutSyncData(userId, hevyWorkoutId, "a".repeat(64)));

        ExerciseTemplate tpl = templateRepository.save(new ExerciseTemplate(userId, "tpl-bench", "tpl-bench", "Bench Press"));
        Workout w = new Workout(userId, hevyWorkoutId, "Push", now.minusSeconds(3600), now);
        w.getSets().add(new WorkoutSet(w, tpl.getId(), 0, 0, SetType.NORMAL, new BigDecimal("100"), 5, null, null, null, new BigDecimal("112.50"), false));
        w.recalculateCleanVolumeKg();
        w = workoutRepository.saveAndFlush(w);

        bodyMeasurementRepository.save(new BodyMeasurement(userId, now, new BigDecimal("80.00"), new BigDecimal("15.00"), "Morning"));

        reportRepository.save(AiCoachingReportDocument.createOrReplace(
            null, userId, w.getId(), hevyWorkoutId, now, AiProviderType.PROMPT_PACK_ONLY,
            false, null, null, "# Prompt", 100,
            new AiCoachingReportDocument.WorkoutMetricsSnapshot(500.0, AcwrZone.INSUFFICIENT_DATA, 0.0, List.of(), List.of()),
            now
        ));
        contextRepository.save(AthleteContextDocument.create(
            userId, w.getId(), ReplyChannel.PWA, null, "Slept 7h",
            AthleteContextExtractor.extract("Slept 7h"), now
        ));
    }
}
