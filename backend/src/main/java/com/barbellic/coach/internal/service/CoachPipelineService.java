package com.barbellic.coach.internal.service;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import com.barbellic.coach.internal.domain.AthleteContextDocument;
import com.barbellic.coach.internal.llm.ActiveLlmConfig;
import com.barbellic.coach.internal.llm.LlmInvocationException;
import com.barbellic.coach.internal.llm.LlmProviderPort;
import com.barbellic.coach.internal.repository.AiCoachingReportRepository;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import com.barbellic.shared.crypto.SecretEncryptionException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class CoachPipelineService {

    private static final int VOLUME_TREND_WINDOW_DAYS = 28;
    private static final int MAX_CHAT_MESSAGE_CHARS = 1_000;
    private static final int MAX_CHAT_HISTORY_TURNS = 10;
    private static final Logger log = LoggerFactory.getLogger(CoachPipelineService.class);

    private final AthleteContextService contextService;
    private final AiCoachingReportRepository reportRepository;
    private final AiCoachSettingsService settingsService;
    private final PromptPackGenerator promptPackGenerator;
    private final LlmProviderPort llmProviderPort;
    private final CoachEventPublisher coachEventPublisher;
    private final Clock clock;

    @Autowired
    public CoachPipelineService(
        AthleteContextService contextService,
        AiCoachingReportRepository reportRepository,
        AiCoachSettingsService settingsService,
        PromptPackGenerator promptPackGenerator,
        LlmProviderPort llmProviderPort,
        CoachEventPublisher coachEventPublisher
    ) {
        this(
            contextService,
            reportRepository,
            settingsService,
            promptPackGenerator,
            llmProviderPort,
            coachEventPublisher,
            Clock.systemUTC()
        );
    }

    public CoachPipelineService(
        AthleteContextService contextService,
        AiCoachingReportRepository reportRepository,
        AiCoachSettingsService settingsService,
        PromptPackGenerator promptPackGenerator,
        LlmProviderPort llmProviderPort,
        CoachEventPublisher coachEventPublisher,
        Clock clock
    ) {
        this.contextService = contextService;
        this.reportRepository = reportRepository;
        this.settingsService = settingsService;
        this.promptPackGenerator = promptPackGenerator;
        this.llmProviderPort = llmProviderPort;
        this.coachEventPublisher = coachEventPublisher;
        this.clock = clock;
    }

    public AiCoachingReportDocument processWorkoutAnalyzed(WorkoutAnalyzedEvent event) {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);

        Optional<AiCoachingReportDocument> existingOpt =
            reportRepository.findByUserIdAndWorkoutId(event.userId(), event.workoutId());
        String existingId = existingOpt.map(AiCoachingReportDocument::id).orElse(null);

        List<AthleteContextDocument> recentNotes =
            contextService.getRecentContext(event.userId(), AthleteContextService.DEFAULT_CONTEXT_WINDOW_DAYS);

        Instant workoutStartedAt = event.workoutStartedAt() != null
            ? event.workoutStartedAt().truncatedTo(ChronoUnit.MILLIS)
            : now;
        Instant trendCutoff = workoutStartedAt.minus(VOLUME_TREND_WINDOW_DAYS, ChronoUnit.DAYS);
        List<AiCoachingReportDocument> reportsLast28Days =
            reportRepository.findReportsForVolumeWindow(event.userId(), trendCutoff, workoutStartedAt);

        var snapshot = AiCoachingReportDocument.WorkoutMetricsSnapshot.fromEvent(event);
        var volumeTrend = VolumeTrendSummary.fromRecentReports(
            reportsLast28Days, event.workoutId(), event.totalVolumeKg(), workoutStartedAt
        );
        var pack = promptPackGenerator.generate(snapshot, volumeTrend, recentNotes, now);

        AiProviderType effectiveProvider = AiProviderType.PROMPT_PACK_ONLY;
        boolean fallbackUsed = false;
        @Nullable String fallbackReason = null;
        @Nullable String analysisMarkdown = null;

        if (event.shouldAutoGenerateReview()) {
            try {
                Optional<ActiveLlmConfig> configOpt = settingsService.resolveActiveConfig();
                if (configOpt.isPresent()) {
                    ActiveLlmConfig config = configOpt.get();
                    try {
                        analysisMarkdown = llmProviderPort.generateCoachingAnalysis(
                            config, pack.reviewSystemPrompt(), pack.reviewUserPrompt()
                        );
                        effectiveProvider = config.provider();
                    } catch (LlmInvocationException ex) {
                        log.warn(
                            "LLM coaching call failed for user {} workout {} on {} ({}); degrading to PROMPT_PACK_ONLY",
                            event.userId(), event.workoutId(), config.provider(), ex.getMessage()
                        );
                        effectiveProvider = AiProviderType.PROMPT_PACK_ONLY;
                        fallbackUsed = true;
                        fallbackReason = ex.getMessage();
                    } catch (CallNotPermittedException ex) {
                        log.warn(
                            "LLM circuit breaker open for user {} workout {} on {}; degrading to PROMPT_PACK_ONLY",
                            event.userId(), event.workoutId(), config.provider()
                        );
                        effectiveProvider = AiProviderType.PROMPT_PACK_ONLY;
                        fallbackUsed = true;
                        fallbackReason = "LLM circuit breaker is open";
                    }
                }
            } catch (SecretEncryptionException ex) {
                log.warn(
                    "Unable to decrypt app-level AI API key ({}); degrading to PROMPT_PACK_ONLY",
                    ex.getMessage()
                );
                effectiveProvider = AiProviderType.PROMPT_PACK_ONLY;
                fallbackUsed = true;
                fallbackReason = "Stored AI API key could not be decrypted";
            }
        }

        AiCoachingReportDocument toSave = AiCoachingReportDocument.createOrReplace(
            existingId,
            event.userId(),
            event.workoutId(),
            event.hevyWorkoutId(),
            workoutStartedAt,
            effectiveProvider,
            fallbackUsed,
            fallbackReason,
            analysisMarkdown,
            pack.portableMarkdown(),
            pack.estimatedTokens(),
            snapshot,
            now
        );
        if (existingOpt.isPresent() && !existingOpt.get().safeConversation().isEmpty()) {
            toSave = toSave.withConversation(existingOpt.get().safeConversation(), now);
        }
        AiCoachingReportDocument saved = reportRepository.save(toSave);

        if (event.shouldAutoGenerateReview()) {
            String reportId = saved.id() != null ? saved.id() : event.workoutId().toString();
            List<CoachReportReadyEvent.AnomalyPrompt> anomalyPrompts = event.anomalies().stream()
                .map(a -> new CoachReportReadyEvent.AnomalyPrompt(
                    a.exerciseId(),
                    a.exerciseIndex(),
                    a.exerciseTitle(),
                    a.calculatedE1rm(),
                    a.baselineMedianE1rm(),
                    a.deviationPct()
                ))
                .toList();

            coachEventPublisher.publishReportReady(new CoachReportReadyEvent(
                event.userId(),
                event.workoutId(),
                reportId,
                saved.modelProvider(),
                saved.analysisMarkdown() == null,
                saved.analysisMarkdown(),
                buildHeadline(event),
                anomalyPrompts,
                saved.generatedAt()
            ));
        }

        return saved;
    }

    public AiCoachingReportDocument getPromptPack(UUID userId, UUID workoutId) {
        AiCoachingReportDocument report = requireReport(userId, workoutId);

        List<AthleteContextDocument> recentNotes =
            contextService.getRecentContext(userId, AthleteContextService.DEFAULT_CONTEXT_WINDOW_DAYS);

        boolean hasNewerNotes = recentNotes.stream()
            .anyMatch(note -> note.createdAt().isAfter(report.generatedAt()));

        if (!hasNewerNotes) {
            return report;
        }

        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        var volumeTrend = buildVolumeTrendForReport(userId, workoutId, report);
        var refreshedPack = promptPackGenerator.generate(report.metricsSnapshot(), volumeTrend, recentNotes, now);

        return reportRepository.save(report.withRefreshedPromptPack(
            refreshedPack.portableMarkdown(),
            refreshedPack.estimatedTokens(),
            now
        ));
    }

    public AiCoachingReportDocument getReport(UUID userId, UUID workoutId) {
        return requireReport(userId, workoutId);
    }

    public AiCoachingReportDocument generateReview(UUID userId, UUID workoutId) {
        AiCoachingReportDocument report = requireReport(userId, workoutId);
        ActiveLlmConfig config = requireActiveConfig();

        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        List<AthleteContextDocument> recentNotes =
            contextService.getRecentContext(userId, AthleteContextService.DEFAULT_CONTEXT_WINDOW_DAYS);
        var volumeTrend = buildVolumeTrendForReport(userId, workoutId, report);
        var pack = promptPackGenerator.generate(report.metricsSnapshot(), volumeTrend, recentNotes, now);

        String analysisMarkdown = invokeLlmOrThrow(
            userId, workoutId, config, "on-demand review",
            () -> llmProviderPort.generateCoachingAnalysis(config, pack.reviewSystemPrompt(), pack.reviewUserPrompt())
        );

        return reportRepository.save(report.withCoachingAnalysis(
            config.provider(),
            analysisMarkdown,
            pack.portableMarkdown(),
            pack.estimatedTokens(),
            now
        ));
    }

    public AiCoachingReportDocument chatOnWorkout(UUID userId, UUID workoutId, String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message is required");
        }
        String trimmedMessage = rawMessage.trim();
        if (trimmedMessage.length() > MAX_CHAT_MESSAGE_CHARS) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "message must be at most " + MAX_CHAT_MESSAGE_CHARS + " characters"
            );
        }

        AiCoachingReportDocument report = requireReport(userId, workoutId);
        ActiveLlmConfig config = requireActiveConfig();

        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        List<AthleteContextDocument> recentNotes =
            contextService.getRecentContext(userId, AthleteContextService.DEFAULT_CONTEXT_WINDOW_DAYS);
        var volumeTrend = buildVolumeTrendForReport(userId, workoutId, report);
        String workoutContext = promptPackGenerator.buildPortableContext(
            report.metricsSnapshot(), volumeTrend, recentNotes, now
        );

        StringBuilder seed = new StringBuilder("Here is my workout log, progression trends, and recovery notes:\n\n")
            .append(workoutContext);
        if (report.analysisMarkdown() != null && !report.analysisMarkdown().isBlank()) {
            seed.append("\n\n### Current Session Review\n").append(report.analysisMarkdown());
        }

        List<LlmProviderPort.ChatTurn> turns = new java.util.ArrayList<>();
        turns.add(new LlmProviderPort.ChatTurn("user", seed.toString()));
        turns.add(new LlmProviderPort.ChatTurn(
            "assistant",
            "I've reviewed your workout log, progression trends, workload, and recovery notes. What would you like to focus on?"
        ));

        List<AiCoachingReportDocument.ChatMessage> existing = report.safeConversation();
        int start = Math.max(0, existing.size() - MAX_CHAT_HISTORY_TURNS);
        for (int i = start; i < existing.size(); i++) {
            var msg = existing.get(i);
            turns.add(new LlmProviderPort.ChatTurn(msg.role(), msg.content()));
        }
        turns.add(new LlmProviderPort.ChatTurn("user", trimmedMessage));

        String reply = invokeLlmOrThrow(
            userId, workoutId, config, "workout chat",
            () -> llmProviderPort.generateChatReply(config, PromptPackGenerator.CHAT_SYSTEM_PROMPT, turns)
        );

        Instant replyTime = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        List<AiCoachingReportDocument.ChatMessage> updated = new java.util.ArrayList<>(existing);
        updated.add(new AiCoachingReportDocument.ChatMessage("user", trimmedMessage, now));
        updated.add(new AiCoachingReportDocument.ChatMessage("assistant", reply, replyTime));

        return reportRepository.save(report.withConversation(updated, replyTime));
    }

    public AiCoachingReportDocument clearWorkoutChat(UUID userId, UUID workoutId) {
        AiCoachingReportDocument report = requireReport(userId, workoutId);
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        return reportRepository.save(report.withConversation(List.of(), now));
    }

    private AiCoachingReportDocument requireReport(UUID userId, UUID workoutId) {
        return reportRepository.findByUserIdAndWorkoutId(userId, workoutId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Coaching report not found"));
    }

    private ActiveLlmConfig requireActiveConfig() {
        try {
            return settingsService.resolveActiveConfig()
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "AI coaching is currently off. Configure an AI provider and API key in Admin AI settings."
                ));
        } catch (SecretEncryptionException ex) {
            log.warn("Unable to decrypt app-level AI API key ({})", ex.getMessage());
            throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Stored AI API key could not be decrypted",
                ex
            );
        }
    }

    private VolumeTrendSummary buildVolumeTrendForReport(
        UUID userId,
        UUID workoutId,
        AiCoachingReportDocument report
    ) {
        Instant anchor = report.effectiveWorkoutStartedAt();
        Instant trendCutoff = anchor.minus(VOLUME_TREND_WINDOW_DAYS, ChronoUnit.DAYS);
        List<AiCoachingReportDocument> reportsLast28Days =
            reportRepository.findReportsForVolumeWindow(userId, trendCutoff, anchor);
        return VolumeTrendSummary.fromRecentReports(
            reportsLast28Days, workoutId, report.metricsSnapshot().totalVolumeKg(), anchor
        );
    }

    private String invokeLlmOrThrow(
        UUID userId,
        UUID workoutId,
        ActiveLlmConfig config,
        String operation,
        java.util.function.Supplier<String> call
    ) {
        try {
            return call.get();
        } catch (LlmInvocationException ex) {
            log.warn(
                "LLM {} call failed for user {} workout {} on {} ({})",
                operation, userId, workoutId, config.provider(), ex.getMessage()
            );
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, ex.getMessage(), ex);
        } catch (CallNotPermittedException ex) {
            log.warn(
                "LLM circuit breaker open for {} user {} workout {} on {}",
                operation, userId, workoutId, config.provider()
            );
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "AI coach is temporarily unavailable. Try again shortly.",
                ex
            );
        }
    }

    private static String buildHeadline(WorkoutAnalyzedEvent event) {
        long prCount = event.exercises().stream().filter(WorkoutAnalyzedEvent.ExerciseInsight::newPersonalRecord).count();
        int anomalyCount = event.anomalies().size();
        return String.format(
            Locale.ROOT,
            "%.0f kg volume | ACWR %.2f (%s) | %d PRs | %d outlier alerts",
            event.totalVolumeKg(),
            event.acwrRatio(),
            event.acwrZone().name(),
            prCount,
            anomalyCount
        );
    }
}
