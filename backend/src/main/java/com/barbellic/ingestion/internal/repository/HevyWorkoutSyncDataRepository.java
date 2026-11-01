package com.barbellic.ingestion.internal.repository;

import com.barbellic.ingestion.internal.domain.HevyWorkoutSyncData;
import com.barbellic.ingestion.internal.domain.HevyWorkoutSyncDataId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HevyWorkoutSyncDataRepository extends JpaRepository<HevyWorkoutSyncData, HevyWorkoutSyncDataId> {

}
