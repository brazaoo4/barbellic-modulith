package com.barbellic.coach;

import com.barbellic.TestcontainersConfiguration;
import com.barbellic.coach.internal.domain.AthleteContextDocument;
import com.barbellic.coach.internal.domain.AthleteContextExtractor;
import com.barbellic.coach.internal.repository.AthleteContextRepository;
import com.barbellic.coach.internal.service.AthleteContextService;
import com.barbellic.shared.event.InboundAthleteReplyEvent;
import com.barbellic.shared.event.ReplyChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AthleteContextRepositoryIntegrationTest {

    @Autowired
    private AthleteContextRepository contextRepository;

    @Autowired
    private AthleteContextService contextService;

    private final UUID userA = UUID.randomUUID();
    private final UUID userB = UUID.randomUUID();

    @BeforeEach
    void cleanCollection() {
        contextRepository.deleteAll();
    }

    @Test
    @DisplayName("14-day sliding window returns only userA notes within last 14 days sorted newest-first")
    void recentContext_filtersByUserAnd14DayWindow() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);

        contextRepository.save(AthleteContextDocument.create(
            userA, null, ReplyChannel.TELEGRAM, "tg-old",
            "Slept 4h, lower back sore",
            AthleteContextExtractor.extract("Slept 4h, lower back sore"),
            now.minus(15, ChronoUnit.DAYS)
        ));
        contextRepository.save(AthleteContextDocument.create(
            userA, null, ReplyChannel.TELEGRAM, "tg-recent",
            "Slept 5.5h, shoulder sore, fatigue 8/10",
            AthleteContextExtractor.extract("Slept 5.5h, shoulder sore, fatigue 8/10"),
            now.minus(3, ChronoUnit.DAYS)
        ));
        contextRepository.save(AthleteContextDocument.create(
            userA, null, ReplyChannel.PWA, null,
            "Feeling fresh today, energy 9/10",
            AthleteContextExtractor.extract("Feeling fresh today, energy 9/10"),
            now.minus(1, ChronoUnit.HOURS)
        ));
        contextRepository.save(AthleteContextDocument.create(
            userB, null, ReplyChannel.PWA, null,
            "User B private note",
            AthleteContextExtractor.extract("User B private note"),
            now
        ));

        List<AthleteContextDocument> results = contextService.getRecentContext(userA, 14);

        assertThat(results).hasSize(2);
        assertThat(results.get(0).sourceChannel()).isEqualTo(ReplyChannel.PWA);
        assertThat(results.get(0).fatigueScore()).isEqualTo(2);
        assertThat(results.get(1).sourceChannel()).isEqualTo(ReplyChannel.TELEGRAM);
        assertThat(results.get(1).extractedSleepHours()).isEqualTo(5.5);
        assertThat(results.get(1).painLocations()).containsExactly("shoulder");
    }

    @Test
    @DisplayName("partialFilter unique index allows multiple null-externalMessageId PWA notes while deduplicating Telegram IDs")
    void partialUniqueIndex_allowsMultipleNullExternalIdsAndDeduplicatesExternalIds() {
        contextService.recordPwaNote(userA, "PWA note 1: tired", null);
        contextService.recordPwaNote(userA, "PWA note 2: left knee aches", null);

        var tgEvent = new InboundAthleteReplyEvent(
            userA, ReplyChannel.TELEGRAM, "Slept 6h", null, "msg_9001", Instant.now()
        );
        contextService.recordInboundReply(tgEvent);
        contextService.recordInboundReply(tgEvent); // duplicate delivery

        List<AthleteContextDocument> saved = contextService.getRecentContext(userA, 14);
        assertThat(saved).hasSize(3);
        assertThat(saved.stream().filter(d -> "msg_9001".equals(d.externalMessageId())).count()).isEqualTo(1);
    }
}
