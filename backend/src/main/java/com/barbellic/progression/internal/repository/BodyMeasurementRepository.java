package com.barbellic.progression.internal.repository;

import com.barbellic.progression.internal.domain.BodyMeasurement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BodyMeasurementRepository extends JpaRepository<BodyMeasurement, UUID> {
    List<BodyMeasurement> findByUserIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(UUID userId, Instant since);
    Optional<BodyMeasurement> findFirstByUserIdOrderByTakenAtDesc(UUID userId);
    Optional<BodyMeasurement> findByIdAndUserId(UUID id, UUID userId);

    @Modifying
    @Query("DELETE FROM BodyMeasurement b WHERE b.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
