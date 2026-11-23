package com.barbellic.coach.internal.repository;

import com.barbellic.coach.internal.domain.AiCoachSettingsDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface AiCoachSettingsRepository extends MongoRepository<AiCoachSettingsDocument, String> {
}
