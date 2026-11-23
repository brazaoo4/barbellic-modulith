package com.barbellic.coach.internal.controller;

import com.barbellic.coach.internal.dto.AdminCoachSettingsResponse;
import com.barbellic.coach.internal.dto.UpdateAdminCoachSettingsRequest;
import com.barbellic.coach.internal.service.AiCoachSettingsService;
import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/coach/settings")
@PreAuthorize("hasRole('ADMIN')")
public class AdminCoachSettingsController {

    private final AiCoachSettingsService settingsService;

    public AdminCoachSettingsController(AiCoachSettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    public ResponseEntity<AdminCoachSettingsResponse> getSettings() {
        var view = settingsService.getEffectiveSettingsView();
        return ResponseEntity.ok(AdminCoachSettingsResponse.fromView(view));
    }

    @PutMapping
    public ResponseEntity<AdminCoachSettingsResponse> updateSettings(
        @CurrentUser AuthenticatedUser admin,
        @RequestBody UpdateAdminCoachSettingsRequest request
    ) {
        if (request == null || request.provider() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provider is required");
        }
        var view = settingsService.updateGlobalOverride(
            admin.userId(),
            request.provider(),
            request.modelName(),
            request.apiKey()
        );
        return ResponseEntity.ok(AdminCoachSettingsResponse.fromView(view));
    }

    @DeleteMapping
    public ResponseEntity<Void> resetToEnvDefaults() {
        settingsService.resetToEnvDefaults();
        return ResponseEntity.noContent().build();
    }
}
