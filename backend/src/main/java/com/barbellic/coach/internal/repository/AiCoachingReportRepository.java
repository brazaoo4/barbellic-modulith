package com.barbellic.coach.internal.repository;

import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiCoachingReportRepository extends MongoRepository<AiCoachingReportDocument, String> {

    Optional<AiCoachingReportDocument> findByUserIdAndWorkoutId(UUID userId, UUID workoutId);

    List<AiCoachingReportDocument> findByUserIdAndGeneratedAtGreaterThanEqualOrderByGeneratedAtDesc(
        UUID userId,
        Instant since
    );
}
