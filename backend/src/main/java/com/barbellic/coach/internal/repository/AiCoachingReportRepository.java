package com.barbellic.coach.internal.repository;

import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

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

    @Query("{ 'userId': ?0, '$or': [ "
        + "{ 'workoutStartedAt': { '$gte': ?1, '$lte': ?2 } }, "
        + "{ 'workoutStartedAt': null, 'generatedAt': { '$gte': ?1, '$lte': ?2 } } "
        + "] }")
    List<AiCoachingReportDocument> findReportsForVolumeWindow(UUID userId, Instant from, Instant to);

    void deleteByUserId(UUID userId);
}
