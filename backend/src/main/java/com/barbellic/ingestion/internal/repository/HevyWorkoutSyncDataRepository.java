package com.barbellic.ingestion.internal.repository;

import com.barbellic.ingestion.internal.domain.HevyWorkoutSyncData;
import com.barbellic.ingestion.internal.domain.HevyWorkoutSyncDataId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface HevyWorkoutSyncDataRepository extends JpaRepository<HevyWorkoutSyncData, HevyWorkoutSyncDataId> {

    @Modifying
    @Query("DELETE FROM HevyWorkoutSyncData s WHERE s.id.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
