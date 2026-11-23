package com.barbellic.coach.internal.service;

import com.barbellic.coach.internal.domain.AthleteContextDocument;
import com.barbellic.coach.internal.domain.AthleteContextExtractor;
import com.barbellic.coach.internal.repository.AthleteContextRepository;
import com.barbellic.shared.event.InboundAthleteReplyEvent;
import com.barbellic.shared.event.ReplyChannel;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class AthleteContextService {

    public static final int DEFAULT_CONTEXT_WINDOW_DAYS = 14;
    private static final int MAX_RAW_TEXT_CHARS = 1_000;
    private static final Logger log = LoggerFactory.getLogger(AthleteContextService.class);

    private final AthleteContextRepository contextRepository;
    private final Clock clock;

    @Autowired
    public AthleteContextService(AthleteContextRepository contextRepository) {
        this(contextRepository, Clock.systemUTC());
    }

    public AthleteContextService(AthleteContextRepository contextRepository, Clock clock) {
        this.contextRepository = contextRepository;
        this.clock = clock;
    }

    public void recordInboundReply(InboundAthleteReplyEvent event) {
        String normalizedText = sanitizeRawText(event.rawText());
        if (normalizedText == null) {
            log.debug("Ignoring blank inbound athlete reply for user {} on {}", event.userId(), event.channel());
            return;
        }

        String externalMessageId = (event.externalMessageId() != null && !event.externalMessageId().isBlank())
            ? event.externalMessageId().trim()
            : null;

        if (externalMessageId != null && contextRepository.existsByUserIdAndSourceChannelAndExternalMessageId(
            event.userId(), event.channel(), externalMessageId)) {
            log.debug("Skipping duplicate inbound reply {} for user {}", externalMessageId, event.userId());
            return;
        }

        var signals = AthleteContextExtractor.extract(normalizedText);
        var document = AthleteContextDocument.create(
            event.userId(),
            event.relatedWorkoutId(),
            event.channel(),
            externalMessageId,
            normalizedText,
            signals,
            event.receivedAt()
        );

        try {
            contextRepository.save(document);
        } catch (DuplicateKeyException ex) {
            log.debug("Concurrent duplicate inbound reply {} ignored for user {}", externalMessageId, event.userId());
        }
    }

    public AthleteContextDocument recordPwaNote(
        UUID userId,
        String rawText,
        @Nullable UUID relatedWorkoutId
    ) {
        String normalizedText = sanitizeRawText(rawText);
        if (normalizedText == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Context note text must not be blank");
        }

        var signals = AthleteContextExtractor.extract(normalizedText);
        var document = AthleteContextDocument.create(
            userId,
            relatedWorkoutId,
            ReplyChannel.PWA,
            null,
            normalizedText,
            signals,
            Instant.now(clock)
        );
        return contextRepository.save(document);
    }

    public List<AthleteContextDocument> getRecentContext(UUID userId, int days) {
        int clampedDays = Math.clamp(days, 1, 90);
        Instant since = Instant.now(clock).minus(clampedDays, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS);
        return contextRepository.findByUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(userId, since);
    }

    private static @Nullable String sanitizeRawText(@Nullable String rawText) {
        if (rawText == null) {
            return null;
        }
        String trimmed = rawText.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= MAX_RAW_TEXT_CHARS
            ? trimmed
            : trimmed.substring(0, MAX_RAW_TEXT_CHARS);
    }
}
