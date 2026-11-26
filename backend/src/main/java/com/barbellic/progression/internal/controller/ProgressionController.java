package com.barbellic.progression.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.progression.internal.dto.DashboardResponse;
import com.barbellic.progression.internal.dto.WorkoutDetailResponse;
import com.barbellic.progression.internal.dto.WorkoutListPageResponse;
import com.barbellic.progression.internal.service.ProgressionDashboardService;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/progression")
public class ProgressionController {

    private final ProgressionDashboardService dashboardService;

    public ProgressionController(ProgressionDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    public record ToggleAnomalyRequest(boolean anomaly) {}

    @GetMapping("/dashboard")
    public ResponseEntity<DashboardResponse> getDashboard(@CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(dashboardService.getDashboard(user.userId()));
    }

    @GetMapping("/workouts")
    public ResponseEntity<WorkoutListPageResponse> listWorkouts(
        @CurrentUser AuthenticatedUser user,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(required = false) @Nullable Boolean hasAnomalies
    ) {
        return ResponseEntity.ok(dashboardService.listWorkouts(user.userId(), page, size, hasAnomalies));
    }

    @GetMapping("/workouts/{workoutId}")
    public ResponseEntity<WorkoutDetailResponse> getWorkoutDetail(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID workoutId
    ) {
        return ResponseEntity.ok(dashboardService.getWorkoutDetail(user.userId(), workoutId));
    }

    @PatchMapping("/workouts/{workoutId}/exercises/{exerciseId}/anomaly")
    public ResponseEntity<Void> toggleWorkoutExerciseAnomaly(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID workoutId,
        @PathVariable UUID exerciseId,
        @RequestBody ToggleAnomalyRequest request
    ) {
        dashboardService.toggleWorkoutExerciseAnomaly(user.userId(), workoutId, exerciseId, request.anomaly());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/sets/{setId}/anomaly")
    public ResponseEntity<Void> toggleSetAnomaly(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID setId,
        @RequestBody ToggleAnomalyRequest request
    ) {
        dashboardService.toggleSetAnomaly(user.userId(), setId, request.anomaly());
        return ResponseEntity.noContent().build();
    }
}
