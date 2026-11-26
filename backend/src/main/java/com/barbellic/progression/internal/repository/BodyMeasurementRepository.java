package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.BodyMeasurement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BodyMeasurementRepository extends JpaRepository<BodyMeasurement, UUID> {
    List<BodyMeasurement> findByUserIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(UUID userId, Instant since);
    Optional<BodyMeasurement> findByIdAndUserId(UUID id, UUID userId);
}
