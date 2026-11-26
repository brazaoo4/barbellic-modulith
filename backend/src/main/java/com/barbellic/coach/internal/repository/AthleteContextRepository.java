package com.barbellic.coach.internal.repository;

import com.barbellic.coach.internal.domain.AthleteContextDocument;
import com.barbellic.shared.event.ReplyChannel;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AthleteContextRepository extends MongoRepository<AthleteContextDocument, String> {

    List<AthleteContextDocument> findByUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
        UUID userId,
        Instant since
    );

    boolean existsByUserIdAndSourceChannelAndExternalMessageId(
        UUID userId,
        ReplyChannel sourceChannel,
        String externalMessageId
    );

    void deleteByUserId(UUID userId);
}
