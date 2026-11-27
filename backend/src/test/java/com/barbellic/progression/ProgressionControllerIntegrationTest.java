package com.barbellic.progression;

import com.barbellic.TestcontainersConfiguration;
import com.barbellic.identity.internal.controller.AuthController;
import com.barbellic.identity.internal.repository.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import com.barbellic.ingestion.event.SetType;
import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.internal.controller.ProgressionController;
import com.barbellic.progression.internal.domain.AnomalyResolution;
import com.barbellic.progression.internal.domain.ExerciseProgressionState;
import com.barbellic.progression.internal.domain.ExerciseProgressionStateId;
import com.barbellic.progression.internal.domain.ExerciseTemplate;
import com.barbellic.progression.internal.domain.Workout;
import com.barbellic.progression.internal.domain.WorkoutAnomalyOverride;
import com.barbellic.progression.internal.domain.WorkoutAnomalyOverrideId;
import com.barbellic.progression.internal.domain.WorkoutSet;
import com.barbellic.progression.internal.dto.CreateBodyMeasurementRequest;
import com.barbellic.progression.internal.repository.BodyMeasurementRepository;
import com.barbellic.progression.internal.repository.ExerciseProgressionStateRepository;
import com.barbellic.progression.internal.repository.ExerciseTemplateRepository;
import com.barbellic.progression.internal.repository.WorkoutAnomalyOverrideRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static com.barbellic.TestCsrfSupport.spaCsrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProgressionControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WorkoutRepository workoutRepository;

    @Autowired
    private ExerciseTemplateRepository templateRepository;

    @Autowired
    private ExerciseProgressionStateRepository stateRepository;

    @Autowired
    private WorkoutAnomalyOverrideRepository overrideRepository;

    @Autowired
    private BodyMeasurementRepository bodyMeasurementRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void cleanState() {
        bodyMeasurementRepository.deleteAll();
        overrideRepository.deleteAll();
        stateRepository.deleteAll();
        workoutRepository.deleteAll();
        templateRepository.deleteAll();
        userRepository.deleteAll();
        Set<String> authKeys = redisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redisTemplate.delete(authKeys);
        }
        Set<String> cacheKeys = redisTemplate.keys("cache:*");
        if (cacheKeys != null && !cacheKeys.isEmpty()) {
            redisTemplate.delete(cacheKeys);
        }
    }

    private Cookie registerAndGetCookie(String email) throws Exception {
        var req = new AuthController.RegisterRequest(email, "Lifter", "Password123!");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        return res.getResponse().getCookie(CookieHelper.ACCESS_COOKIE);
    }

    @Test
    @DisplayName("GET /workouts: supports pagination, newest-first sorting, hasAnomalies filter, and tenant isolation")
    void listWorkouts_paginatesAndFiltersByAnomalyState() throws Exception {
        Cookie cookieA = registerAndGetCookie("workouts_a@barbellic.io");
        Cookie cookieB = registerAndGetCookie("workouts_b@barbellic.io");
        UUID userA = userRepository.findByEmail("workouts_a@barbellic.io").orElseThrow().getId();
        UUID userB = userRepository.findByEmail("workouts_b@barbellic.io").orElseThrow().getId();

        ExerciseTemplate bench = templateRepository.save(new ExerciseTemplate(userA, "tpl_bench", "tpl_bench", "Bench Press"));
        ExerciseTemplate cable = templateRepository.save(new ExerciseTemplate(userA, "tpl_cable", "tpl_cable", "Cable Fly"));
        ExerciseTemplate bBench = templateRepository.save(new ExerciseTemplate(userB, "tpl_bench", "tpl_bench", "Bench Press"));

        Workout w1 = new Workout(userA, "hw_1", "Older Clean", Instant.parse("2026-11-10T10:00:00Z"), null);
        w1.getSets().add(new WorkoutSet(w1, bench.getId(), 0, 0, SetType.NORMAL, new BigDecimal("100.00"), 5, null, null, null, new BigDecimal("112.50"), false));
        w1.recalculateCleanVolumeKg();
        workoutRepository.save(w1);

        Workout w2 = new Workout(userA, "hw_2", "Anomalous Session", Instant.parse("2026-11-15T10:00:00Z"), null);
        w2.getSets().add(new WorkoutSet(w2, bench.getId(), 0, 0, SetType.NORMAL, new BigDecimal("102.50"), 5, null, null, null, new BigDecimal("115.31"), false));
        w2.getSets().add(new WorkoutSet(w2, cable.getId(), 1, 0, SetType.NORMAL, new BigDecimal("80.00"), 10, null, null, null, new BigDecimal("106.67"), true));
        w2.recalculateCleanVolumeKg();
        workoutRepository.save(w2);

        Workout w3 = new Workout(userA, "hw_3", "Newest Clean", Instant.parse("2026-11-20T10:00:00Z"), Instant.parse("2026-11-20T11:00:00Z"));
        w3.getSets().add(new WorkoutSet(w3, bench.getId(), 0, 0, SetType.NORMAL, new BigDecimal("105.00"), 5, null, null, null, new BigDecimal("118.13"), false));
        w3.recalculateCleanVolumeKg();
        workoutRepository.save(w3);

        Workout wb = new Workout(userB, "hw_b", "User B Workout", Instant.parse("2026-11-21T10:00:00Z"), null);
        wb.getSets().add(new WorkoutSet(wb, bBench.getId(), 0, 0, SetType.NORMAL, new BigDecimal("60.00"), 10, null, null, null, new BigDecimal("80.00"), true));
        wb.recalculateCleanVolumeKg();
        workoutRepository.save(wb);

        // Page 0 size 2 -> newest two for userA
        mockMvc.perform(get("/api/v1/progression/workouts?page=0&size=2").cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.hasNext").value(true))
            .andExpect(jsonPath("$.items[0].title").value("Newest Clean"))
            .andExpect(jsonPath("$.items[0].hasAnomalies").value(false))
            .andExpect(jsonPath("$.items[1].title").value("Anomalous Session"))
            .andExpect(jsonPath("$.items[1].hasAnomalies").value(true))
            .andExpect(jsonPath("$.items[1].exerciseCount").value(2));

        // Filter hasAnomalies=true
        mockMvc.perform(get("/api/v1/progression/workouts?hasAnomalies=true").cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].title").value("Anomalous Session"));

        // Filter hasAnomalies=false
        mockMvc.perform(get("/api/v1/progression/workouts?hasAnomalies=false").cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2));

        // User B sees only their own workout
        mockMvc.perform(get("/api/v1/progression/workouts").cookie(cookieB))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].title").value("User B Workout"));
    }

    @Test
    @DisplayName("GET /workouts/{id}: returns ordered exercise blocks (including repeated exerciseIndex), sets, overrides, and 404 cross-tenant")
    void getWorkoutDetail_groupsByExerciseIndexAndEnforcesTenantIsolation() throws Exception {
        Cookie cookieA = registerAndGetCookie("detail_a@barbellic.io");
        Cookie cookieB = registerAndGetCookie("detail_b@barbellic.io");
        UUID userA = userRepository.findByEmail("detail_a@barbellic.io").orElseThrow().getId();

        ExerciseTemplate bench = templateRepository.save(new ExerciseTemplate(userA, "tpl_bench", "tpl_bench", "Bench Press"));
        ExerciseTemplate row = templateRepository.save(new ExerciseTemplate(userA, "tpl_row", "tpl_row", "Cable Row"));

        Workout workout = new Workout(userA, "hw_det", "Upper Push/Pull", Instant.parse("2026-11-22T10:00:00Z"), Instant.parse("2026-11-22T11:10:00Z"));
        workout.getSets().add(new WorkoutSet(workout, bench.getId(), 0, 0, SetType.WARMUP, new BigDecimal("50.00"), 8, null, null, null, null, false));
        workout.getSets().add(new WorkoutSet(workout, bench.getId(), 0, 1, SetType.NORMAL, new BigDecimal("100.00"), 5, new BigDecimal("8.5"), null, null, new BigDecimal("112.50"), false));
        workout.getSets().add(new WorkoutSet(workout, row.getId(), 1, 0, SetType.NORMAL, new BigDecimal("120.00"), 8, null, null, null, new BigDecimal("149.17"), true));
        // Repeated exerciseId at exerciseIndex=2 (finisher block)
        workout.getSets().add(new WorkoutSet(workout, bench.getId(), 2, 0, SetType.DROPSET, new BigDecimal("70.00"), 12, null, null, null, new BigDecimal("100.80"), false));
        workout.recalculateCleanVolumeKg();
        workout = workoutRepository.save(workout);

        overrideRepository.save(new WorkoutAnomalyOverride(
            new WorkoutAnomalyOverrideId(userA, "hw_det", "tpl_row"),
            AnomalyResolution.CONFIRMED_ANOMALY
        ));

        mockMvc.perform(get("/api/v1/progression/workouts/{id}", workout.getId()).cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Upper Push/Pull"))
            .andExpect(jsonPath("$.hasAnomalies").value(true))
            .andExpect(jsonPath("$.exercises.length()").value(3))
            .andExpect(jsonPath("$.exercises[0].exerciseTitle").value("Bench Press"))
            .andExpect(jsonPath("$.exercises[0].exerciseIndex").value(0))
            .andExpect(jsonPath("$.exercises[0].sets.length()").value(2))
            .andExpect(jsonPath("$.exercises[1].exerciseTitle").value("Cable Row"))
            .andExpect(jsonPath("$.exercises[1].hasAnomalies").value(true))
            .andExpect(jsonPath("$.exercises[1].overrideResolution").value("CONFIRMED_ANOMALY"))
            .andExpect(jsonPath("$.exercises[2].exerciseTitle").value("Bench Press"))
            .andExpect(jsonPath("$.exercises[2].exerciseIndex").value(2));

        // Cross-tenant returns 404
        mockMvc.perform(get("/api/v1/progression/workouts/{id}", workout.getId()).cookie(cookieB))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PATCH /workouts/{id}/exercises/{exId}/anomaly: toggles all working sets, updates volume & override, and returns 404 cross-tenant")
    void toggleWorkoutExerciseAnomaly_updatesSetsVolumeAndEnforcesIsolation() throws Exception {
        Cookie cookieA = registerAndGetCookie("toggle_a@barbellic.io");
        Cookie cookieB = registerAndGetCookie("toggle_b@barbellic.io");
        UUID userA = userRepository.findByEmail("toggle_a@barbellic.io").orElseThrow().getId();

        ExerciseTemplate cable = templateRepository.save(new ExerciseTemplate(userA, "tpl_cable", "tpl_cable", "Cable Fly"));
        ExerciseTemplate absent = templateRepository.save(new ExerciseTemplate(userA, "tpl_absent", "tpl_absent", "Lat Pulldown"));

        Workout workout = new Workout(userA, "hw_tog", "Chest", Instant.parse("2026-11-23T10:00:00Z"), null);
        workout.getSets().add(new WorkoutSet(workout, cable.getId(), 0, 0, SetType.NORMAL, new BigDecimal("60.00"), 10, null, null, null, new BigDecimal("80.00"), true));
        workout.getSets().add(new WorkoutSet(workout, cable.getId(), 0, 1, SetType.NORMAL, new BigDecimal("50.00"), 15, null, null, null, null, true));
        workout.recalculateCleanVolumeKg();
        workout = workoutRepository.save(workout);
        assertThat(workout.getTotalVolumeKg()).isEqualByComparingTo("0.00");

        // Unflag via exercise-level endpoint -> volume becomes 60*10 + 50*15 = 1350
        mockMvc.perform(patch("/api/v1/progression/workouts/{wId}/exercises/{eId}/anomaly", workout.getId(), cable.getId())
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProgressionController.ToggleAnomalyRequest(false))))
            .andExpect(status().isNoContent());

        Workout updated = workoutRepository.findDetailedByIdAndUserId(workout.getId(), userA).orElseThrow();
        assertThat(updated.getTotalVolumeKg()).isEqualByComparingTo("1350.00");
        assertThat(updated.getSets()).allSatisfy(s -> assertThat(s.isAnomaly()).isFalse());
        assertThat(overrideRepository.findById(new WorkoutAnomalyOverrideId(userA, "hw_tog", "tpl_cable")))
            .get().extracting(WorkoutAnomalyOverride::getResolution).isEqualTo(AnomalyResolution.CONFIRMED_REAL);

        ExerciseProgressionState state = stateRepository.findById(new ExerciseProgressionStateId(userA, cable.getId())).orElseThrow();
        assertThat(state.getBestE1rmKg()).isEqualByComparingTo("80.00");

        // Exercise not present in workout -> 404
        mockMvc.perform(patch("/api/v1/progression/workouts/{wId}/exercises/{eId}/anomaly", workout.getId(), absent.getId())
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProgressionController.ToggleAnomalyRequest(true))))
            .andExpect(status().isNotFound());

        // Cross-tenant -> 404
        mockMvc.perform(patch("/api/v1/progression/workouts/{wId}/exercises/{eId}/anomaly", workout.getId(), cable.getId())
                .cookie(cookieB)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProgressionController.ToggleAnomalyRequest(true))))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /exercises/{id}: returns chronological time series, flagged sessions, state, and 404 cross-tenant")
    void getExerciseDetail_returnsChronologicalSeriesAndFlaggedSessions() throws Exception {
        Cookie cookieA = registerAndGetCookie("ex_a@barbellic.io");
        Cookie cookieB = registerAndGetCookie("ex_b@barbellic.io");
        UUID userA = userRepository.findByEmail("ex_a@barbellic.io").orElseThrow().getId();

        ExerciseTemplate squat = templateRepository.save(new ExerciseTemplate(userA, "tpl_squat", "tpl_squat", "Back Squat"));
        stateRepository.save(new ExerciseProgressionState(
            new ExerciseProgressionStateId(userA, squat.getId()),
            new BigDecimal("162.00"),
            TrendStatus.GAINING,
            new BigDecimal("145.00")
        ));

        Workout wOld = new Workout(userA, "hw_old", "Squat Day 1", Instant.parse("2026-11-10T10:00:00Z"), null);
        wOld.getSets().add(new WorkoutSet(wOld, squat.getId(), 0, 0, SetType.NORMAL, new BigDecimal("140.00"), 5, null, null, null, new BigDecimal("157.50"), false));
        wOld.recalculateCleanVolumeKg();
        workoutRepository.save(wOld);

        Workout wFlagged = new Workout(userA, "hw_flag", "Squat Outlier", Instant.parse("2026-11-15T10:00:00Z"), null);
        wFlagged.getSets().add(new WorkoutSet(wFlagged, squat.getId(), 0, 0, SetType.NORMAL, new BigDecimal("220.00"), 5, null, null, null, new BigDecimal("247.50"), true));
        wFlagged.recalculateCleanVolumeKg();
        workoutRepository.save(wFlagged);

        Workout wNew = new Workout(userA, "hw_new", "Squat Day 2", Instant.parse("2026-11-20T10:00:00Z"), null);
        wNew.getSets().add(new WorkoutSet(wNew, squat.getId(), 0, 0, SetType.NORMAL, new BigDecimal("144.00"), 5, null, null, null, new BigDecimal("162.00"), false));
        wNew.recalculateCleanVolumeKg();
        workoutRepository.save(wNew);

        overrideRepository.save(new WorkoutAnomalyOverride(
            new WorkoutAnomalyOverrideId(userA, "hw_flag", "tpl_squat"),
            AnomalyResolution.CONFIRMED_ANOMALY
        ));

        mockMvc.perform(get("/api/v1/progression/exercises/{id}", squat.getId()).cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.exerciseTitle").value("Back Squat"))
            .andExpect(jsonPath("$.bestE1rmKg").value(162.0))
            .andExpect(jsonPath("$.trend").value("GAINING"))
            .andExpect(jsonPath("$.suggestedNextWeightKg").value(145.0))
            .andExpect(jsonPath("$.sessions.length()").value(3))
            .andExpect(jsonPath("$.sessions[0].workoutTitle").value("Squat Day 1"))
            .andExpect(jsonPath("$.sessions[1].workoutTitle").value("Squat Outlier"))
            .andExpect(jsonPath("$.sessions[1].anomalous").value(true))
            .andExpect(jsonPath("$.sessions[1].overrideResolution").value("CONFIRMED_ANOMALY"))
            .andExpect(jsonPath("$.sessions[2].workoutTitle").value("Squat Day 2"))
            .andExpect(jsonPath("$.flaggedSessions.length()").value(1))
            .andExpect(jsonPath("$.flaggedSessions[0].workoutTitle").value("Squat Outlier"));

        mockMvc.perform(get("/api/v1/progression/exercises/{id}", squat.getId()).cookie(cookieB))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /volume/weekly & GET /dashboard: aggregates clean volume, zero-fills idle weeks, and avoids lazy set loads")
    void getWeeklyVolumeAndDashboard_zeroFillsAndExcludesAnomalies() throws Exception {
        Cookie cookieA = registerAndGetCookie("vol_a@barbellic.io");
        UUID userA = userRepository.findByEmail("vol_a@barbellic.io").orElseThrow().getId();

        ExerciseTemplate bench = templateRepository.save(new ExerciseTemplate(userA, "tpl_bench", "tpl_bench", "Bench Press"));
        Instant recentTime = Instant.now().minus(1, ChronoUnit.DAYS);

        Workout wClean = new Workout(userA, "hw_v1", "Push", recentTime, null);
        wClean.getSets().add(new WorkoutSet(wClean, bench.getId(), 0, 0, SetType.NORMAL, new BigDecimal("100.00"), 10, null, null, null, new BigDecimal("133.33"), false));
        wClean.getSets().add(new WorkoutSet(wClean, bench.getId(), 1, 0, SetType.NORMAL, new BigDecimal("300.00"), 10, null, null, null, new BigDecimal("400.00"), true));
        wClean.recalculateCleanVolumeKg();
        workoutRepository.save(wClean);

        mockMvc.perform(get("/api/v1/progression/volume/weekly?weeks=4").cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(4))
            .andExpect(jsonPath("$[0].totalVolumeKg").value(0.0))
            .andExpect(jsonPath("$[3].totalVolumeKg").value(1000.0))
            .andExpect(jsonPath("$[3].workoutCount").value(1));

        mockMvc.perform(get("/api/v1/progression/dashboard").cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalVolumeLast30DaysKg").value(1000.0))
            .andExpect(jsonPath("$.workoutsCompletedLast30Days").value(1))
            .andExpect(jsonPath("$.recentWorkouts[0].totalSets").value(2))
            .andExpect(jsonPath("$.recentWorkouts[0].hasAnomalies").value(true));
    }

    @Test
    @DisplayName("Body measurements CRUD: validates bounds (400), creates (201), lists ASC, and enforces cross-tenant 404 on delete")
    void bodyMeasurementsCrud_validatesAndEnforcesTenantIsolation() throws Exception {
        Cookie cookieA = registerAndGetCookie("bm_a@barbellic.io");
        Cookie cookieB = registerAndGetCookie("bm_b@barbellic.io");

        // Invalid payload: neither weightKg nor bodyFat
        var emptyReq = new CreateBodyMeasurementRequest(Instant.now(), null, null, "empty");
        mockMvc.perform(post("/api/v1/progression/body-measurements")
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(emptyReq)))
            .andExpect(status().isBadRequest());

        // Invalid weightKg out of bounds
        var badWeightReq = new CreateBodyMeasurementRequest(Instant.now(), 600.0, 15.0, null);
        mockMvc.perform(post("/api/v1/progression/body-measurements")
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(badWeightReq)))
            .andExpect(status().isBadRequest());

        Instant t1 = Instant.now().minus(5, ChronoUnit.DAYS);
        Instant t2 = Instant.now().minus(1, ChronoUnit.DAYS);

        MvcResult created1 = mockMvc.perform(post("/api/v1/progression/body-measurements")
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateBodyMeasurementRequest(t2, 81.4, 14.2, "Morning"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.weightKg").value(81.4))
            .andExpect(jsonPath("$.bodyFat").value(14.2))
            .andReturn();

        mockMvc.perform(post("/api/v1/progression/body-measurements")
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateBodyMeasurementRequest(t1, 82.0, null, null))))
            .andExpect(status().isCreated());

        // Listed oldest -> newest
        mockMvc.perform(get("/api/v1/progression/body-measurements?days=30").cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].weightKg").value(82.0))
            .andExpect(jsonPath("$[1].weightKg").value(81.4));

        JsonNode createdNode = objectMapper.readTree(created1.getResponse().getContentAsString());
        UUID measurementId = UUID.fromString(createdNode.get("id").asText());

        // Cross-tenant delete -> 404
        mockMvc.perform(delete("/api/v1/progression/body-measurements/{id}", measurementId).cookie(cookieB).with(spaCsrf()))
            .andExpect(status().isNotFound());

        // Owner delete -> 204
        mockMvc.perform(delete("/api/v1/progression/body-measurements/{id}", measurementId).cookie(cookieA).with(spaCsrf()))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/progression/body-measurements?days=30").cookie(cookieA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @DisplayName("PATCH /exercises/{id}/unilateral: retroactively recalculates e1RM, trend, and next target while preserving volume")
    void toggleExerciseUnilateral_recalculatesHistoryAndEnforcesTenantIsolation() throws Exception {
        Cookie cookieA = registerAndGetCookie("uni_a@barbellic.io");
        Cookie cookieB = registerAndGetCookie("uni_b@barbellic.io");
        UUID userA = userRepository.findByEmail("uni_a@barbellic.io").orElseThrow().getId();

        ExerciseTemplate curls = templateRepository.save(new ExerciseTemplate(userA, "tpl_leg_curl", "tpl_leg_curl", "Standing Leg Curls"));
        stateRepository.save(new ExerciseProgressionState(
            new ExerciseProgressionStateId(userA, curls.getId()),
            null,
            TrendStatus.INSUFFICIENT,
            null
        ));

        double[] weights = {15.0, 17.5, 20.0, 20.0, 22.5};
        int[] reps = {20, 20, 20, 22, 22};
        for (int i = 0; i < 5; i++) {
            Workout w = new Workout(
                userA,
                "hw_uni_" + i,
                "Lower " + (i + 1),
                Instant.now().minus(25L - i * 5L, ChronoUnit.DAYS),
                null
            );
            w.getSets().add(new WorkoutSet(
                w, curls.getId(), 0, 0, SetType.NORMAL,
                BigDecimal.valueOf(weights[i]), reps[i], null, null, null, null, false
            ));
            w.recalculateCleanVolumeKg();
            workoutRepository.save(w);
        }

        mockMvc.perform(patch("/api/v1/progression/exercises/{id}/unilateral", curls.getId())
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProgressionController.ToggleUnilateralRequest(true))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unilateral").value(true))
            .andExpect(jsonPath("$.bestE1rmKg").value(31.15))
            .andExpect(jsonPath("$.trend").value("GAINING"))
            .andExpect(jsonPath("$.suggestedNextWeightKg").value(22.5))
            .andExpect(jsonPath("$.sessions.length()").value(5))
            .andExpect(jsonPath("$.sessions[4].bestE1rmKg").value(31.15))
            .andExpect(jsonPath("$.sessions[4].exerciseVolumeKg").value(495.0));

        // Toggling back to standard mode clears high-rep e1RM and returns INSUFFICIENT
        mockMvc.perform(patch("/api/v1/progression/exercises/{id}/unilateral", curls.getId())
                .cookie(cookieA)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProgressionController.ToggleUnilateralRequest(false))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unilateral").value(false))
            .andExpect(jsonPath("$.bestE1rmKg").doesNotExist())
            .andExpect(jsonPath("$.trend").value("INSUFFICIENT"));

        // Cross-tenant returns 404
        mockMvc.perform(patch("/api/v1/progression/exercises/{id}/unilateral", curls.getId())
                .cookie(cookieB)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ProgressionController.ToggleUnilateralRequest(true))))
            .andExpect(status().isNotFound());
    }
}
