package com.barbellic.progression.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.progression.internal.dto.BodyMeasurementResponse;
import com.barbellic.progression.internal.dto.CreateBodyMeasurementRequest;
import com.barbellic.progression.internal.service.BodyMeasurementService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/progression/body-measurements")
public class BodyMeasurementController {

    private final BodyMeasurementService measurementService;

    public BodyMeasurementController(BodyMeasurementService measurementService) {
        this.measurementService = measurementService;
    }

    @GetMapping
    public ResponseEntity<List<BodyMeasurementResponse>> listMeasurements(
        @CurrentUser AuthenticatedUser user,
        @RequestParam(defaultValue = "90") int days
    ) {
        return ResponseEntity.ok(measurementService.listMeasurements(user.userId(), days));
    }

    @PostMapping
    public ResponseEntity<BodyMeasurementResponse> recordMeasurement(
        @CurrentUser AuthenticatedUser user,
        @RequestBody CreateBodyMeasurementRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(measurementService.recordMeasurement(user.userId(), request));
    }

    @DeleteMapping("/{measurementId}")
    public ResponseEntity<Void> deleteMeasurement(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID measurementId
    ) {
        measurementService.deleteMeasurement(user.userId(), measurementId);
        return ResponseEntity.noContent().build();
    }
}
