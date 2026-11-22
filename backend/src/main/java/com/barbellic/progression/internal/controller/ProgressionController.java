package com.barbellic.progression.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.progression.internal.dto.DashboardResponse;
import com.barbellic.progression.internal.service.ProgressionDashboardService;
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
