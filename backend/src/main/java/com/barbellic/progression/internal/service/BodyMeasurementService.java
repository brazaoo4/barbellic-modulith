package com.barbellic.progression.internal.service;

import com.barbellic.progression.internal.domain.BodyMeasurement;
import com.barbellic.progression.internal.dto.BodyMeasurementResponse;
import com.barbellic.progression.internal.dto.CreateBodyMeasurementRequest;
import com.barbellic.progression.internal.repository.BodyMeasurementRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class BodyMeasurementService {

    private static final int MAX_DAYS = 3650;
    private static final int MAX_NOTES_LENGTH = 1000;

    private final BodyMeasurementRepository repository;

    public BodyMeasurementService(BodyMeasurementRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<BodyMeasurementResponse> listMeasurements(UUID userId, int days) {
        int clampedDays = Math.clamp(days, 1, MAX_DAYS);
        Instant since = Instant.now().minus(clampedDays, ChronoUnit.DAYS);
        return repository.findByUserIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(userId, since)
            .stream()
            .map(BodyMeasurementResponse::fromEntity)
            .toList();
    }

    @Transactional
    public BodyMeasurementResponse recordMeasurement(UUID userId, @Nullable CreateBodyMeasurementRequest request) {
        if (request == null || request.takenAt() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "takenAt is required");
        }
        if (request.weightKg() == null && request.bodyFat() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one of weightKg or bodyFat is required");
        }

        BigDecimal weightKg = null;
        if (request.weightKg() != null) {
            double w = request.weightKg();
            if (!Double.isFinite(w) || w <= 0.0 || w > 500.0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "weightKg must be between 0 and 500");
            }
            weightKg = BigDecimal.valueOf(w).setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal bodyFat = null;
        if (request.bodyFat() != null) {
            double bf = request.bodyFat();
            if (!Double.isFinite(bf) || bf < 1.0 || bf > 75.0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bodyFat must be between 1 and 75");
            }
            bodyFat = BigDecimal.valueOf(bf).setScale(2, RoundingMode.HALF_UP);
        }

        String notes = null;
        if (request.notes() != null) {
            String trimmed = request.notes().trim();
            if (trimmed.length() > MAX_NOTES_LENGTH) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "notes must be 1000 characters or fewer");
            }
            if (!trimmed.isEmpty()) {
                notes = trimmed;
            }
        }

        BodyMeasurement saved = repository.save(new BodyMeasurement(
            userId,
            request.takenAt(),
            weightKg,
            bodyFat,
            notes
        ));
        return BodyMeasurementResponse.fromEntity(saved);
    }

    @Transactional
    public void deleteMeasurement(UUID userId, UUID measurementId) {
        BodyMeasurement entity = repository.findByIdAndUserId(measurementId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Body measurement not found"));
        repository.delete(entity);
    }
}
