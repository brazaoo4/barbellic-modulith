package com.barbellic.coach;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import com.barbellic.coach.internal.domain.AthleteContextDocument;
import com.barbellic.coach.internal.domain.AthleteContextExtractor;
import com.barbellic.coach.internal.llm.ActiveLlmConfig;
import com.barbellic.coach.internal.llm.LlmInvocationException;
import com.barbellic.coach.internal.llm.LlmProviderPort;
import com.barbellic.coach.internal.repository.AiCoachingReportRepository;
import com.barbellic.coach.internal.service.AiCoachSettingsService;
import com.barbellic.coach.internal.service.AthleteContextService;
import com.barbellic.coach.internal.service.CoachEventPublisher;
import com.barbellic.coach.internal.service.CoachPipelineService;
import com.barbellic.coach.internal.service.PromptPackGenerator;
import com.barbellic.progression.event.AcwrZone;
import com.barbellic.progression.event.TrendStatus;
import com.barbellic.progression.event.WorkoutAnalyzedEvent;
import com.barbellic.shared.event.ReplyChannel;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CoachPipelineServiceTest {

    @Mock
    private AthleteContextService contextService;
    @Mock
    private AiCoachingReportRepository reportRepository;
    @Mock
    private AiCoachSettingsService settingsService;
    @Mock
    private LlmProviderPort llmProviderPort;
    @Mock
    private CoachEventPublisher coachEventPublisher;

    private final Instant fixedNow = Instant.parse("2026-11-22T12:00:00Z");
    private CoachPipelineService pipelineService;

    private final UUID userA = UUID.randomUUID();
    private final UUID userB = UUID.randomUUID();
    private final UUID workoutId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        pipelineService = new CoachPipelineService(
            contextService,
            reportRepository,
            settingsService,
            new PromptPackGenerator(),
            llmProviderPort,
            coachEventPublisher,
            Clock.fixed(fixedNow, ZoneOffset.UTC)
        );
    }

    private final Instant workoutStartedAt = Instant.parse("2026-11-22T10:30:00Z");

    private WorkoutAnalyzedEvent sampleEvent() {
        return new WorkoutAnalyzedEvent(
            userA,
            workoutId,
            "hevy_w_1",
            workoutStartedAt,
            9200.0,
            AcwrZone.SWEET_SPOT,
            1.08,
            List.of(new WorkoutAnalyzedEvent.ExerciseInsight(
                UUID.randomUUID(), "Squat", 180.0, TrendStatus.GAINING, 152.5, true
            )),
            List.of(new WorkoutAnalyzedEvent.AnomalyFlag(
                UUID.randomUUID(), 1, "Cable Row", 120.0, 75.0, 60.0
            ))
        );
    }

    @Test
    @DisplayName("processWorkoutAnalyzed: PROMPT_PACK_ONLY saves prompt pack without calling LLM and emits CoachReportReadyEvent")
    void process_promptPackOnly_savesReportAndPublishesEvent() {
        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.empty());
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of());
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(workoutStartedAt)))
            .thenReturn(List.of());
        when(settingsService.resolveActiveConfig()).thenReturn(Optional.empty());
        when(reportRepository.save(any())).thenAnswer(inv -> {
            AiCoachingReportDocument d = inv.getArgument(0);
            return AiCoachingReportDocument.createOrReplace(
                "mongo_id_1", d.userId(), d.workoutId(), d.hevyWorkoutId(), d.workoutStartedAt(),
                d.modelProvider(), d.fallbackUsed(), d.fallbackReason(),
                d.analysisMarkdown(), d.portablePromptPackMarkdown(),
                d.estimatedPromptTokens(), d.metricsSnapshot(), d.generatedAt()
            );
        });

        AiCoachingReportDocument result = pipelineService.processWorkoutAnalyzed(sampleEvent());

        assertThat(result.modelProvider()).isEqualTo(AiProviderType.PROMPT_PACK_ONLY);
        assertThat(result.workoutStartedAt()).isEqualTo(workoutStartedAt);
        assertThat(result.analysisMarkdown()).isNull();
        assertThat(result.fallbackUsed()).isFalse();
        assertThat(result.estimatedPromptTokens()).isLessThan(1_500);
        verifyNoInteractions(llmProviderPort);

        ArgumentCaptor<CoachReportReadyEvent> eventCaptor = ArgumentCaptor.forClass(CoachReportReadyEvent.class);
        verify(coachEventPublisher).publishReportReady(eventCaptor.capture());
        assertThat(eventCaptor.getValue().promptPackOnly()).isTrue();
        assertThat(eventCaptor.getValue().reportId()).isEqualTo("mongo_id_1");
        assertThat(eventCaptor.getValue().anomalies()).singleElement().satisfies(a ->
            assertThat(a.exerciseTitle()).isEqualTo("Cable Row")
        );
    }

    @Test
    @DisplayName("processWorkoutAnalyzed: LLM failure gracefully falls back to PROMPT_PACK_ONLY and still emits event")
    void process_llmFailure_fallsBackWithoutThrowingPoisonPill() {
        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.empty());
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of());
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(workoutStartedAt)))
            .thenReturn(List.of());
        when(settingsService.resolveActiveConfig()).thenReturn(Optional.of(
            new ActiveLlmConfig(AiProviderType.GROQ, "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", "gsk")
        ));
        when(llmProviderPort.generateCoachingAnalysis(any(), any(), any()))
            .thenThrow(new LlmInvocationException("Groq timeout", true));
        when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AiCoachingReportDocument result = pipelineService.processWorkoutAnalyzed(sampleEvent());

        assertThat(result.modelProvider()).isEqualTo(AiProviderType.PROMPT_PACK_ONLY);
        assertThat(result.fallbackUsed()).isTrue();
        assertThat(result.fallbackReason()).contains("Groq timeout");
        assertThat(result.analysisMarkdown()).isNull();
        verify(coachEventPublisher).publishReportReady(any());
    }

    @Test
    @DisplayName("processWorkoutAnalyzed: open llmApi circuit breaker degrades cleanly to PROMPT_PACK_ONLY")
    void process_openCircuitBreaker_fallsBackWithoutThrowingToDlt() {
        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.empty());
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of());
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(workoutStartedAt)))
            .thenReturn(List.of());
        when(settingsService.resolveActiveConfig()).thenReturn(Optional.of(
            new ActiveLlmConfig(AiProviderType.GEMINI, "https://generativelanguage.googleapis.com/v1beta/openai/", "gemini-3.5-flash-lite", "key")
        ));
        when(llmProviderPort.generateCoachingAnalysis(any(), any(), any()))
            .thenThrow(CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("llmApi")));
        when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AiCoachingReportDocument result = pipelineService.processWorkoutAnalyzed(sampleEvent());

        assertThat(result.modelProvider()).isEqualTo(AiProviderType.PROMPT_PACK_ONLY);
        assertThat(result.fallbackUsed()).isTrue();
        assertThat(result.fallbackReason()).isEqualTo("LLM circuit breaker is open");
        verify(coachEventPublisher).publishReportReady(any());
    }

    @Test
    @DisplayName("processWorkoutAnalyzed: replay preserves existing MongoDB id for idempotent upsert")
    void process_replay_preservesExistingDocumentId() {
        var existing = AiCoachingReportDocument.createOrReplace(
            "existing_mongo_id", userA, workoutId, "hevy_w_1", workoutStartedAt,
            AiProviderType.PROMPT_PACK_ONLY, false, null, null, "old prompt", 120,
            AiCoachingReportDocument.WorkoutMetricsSnapshot.fromEvent(sampleEvent()),
            fixedNow.minusSeconds(300)
        );
        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.of(existing));
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of());
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(workoutStartedAt)))
            .thenReturn(List.of(existing));
        when(settingsService.resolveActiveConfig()).thenReturn(Optional.of(
            new ActiveLlmConfig(AiProviderType.OLLAMA, "http://localhost:11434/v1", "llama3.2", null)
        ));
        when(llmProviderPort.generateCoachingAnalysis(any(), any(), any())).thenReturn("**Session Verdict**\nGreat PR!");
        when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AiCoachingReportDocument updated = pipelineService.processWorkoutAnalyzed(sampleEvent());

        assertThat(updated.id()).isEqualTo("existing_mongo_id");
        assertThat(updated.modelProvider()).isEqualTo(AiProviderType.OLLAMA);
        assertThat(updated.analysisMarkdown()).isEqualTo("**Session Verdict**\nGreat PR!");
    }

    @Test
    @DisplayName("getPromptPack: regenerates prompt pack when athlete records a newer note while preserving workoutStartedAt anchor")
    void getPromptPack_newerNoteExists_regeneratesMarkdown() {
        Instant historicalWorkoutTime = Instant.parse("2026-11-08T10:00:00Z");
        var olderReport = AiCoachingReportDocument.createOrReplace(
            "rep_1", userA, workoutId, "hevy_w_1", historicalWorkoutTime,
            AiProviderType.PROMPT_PACK_ONLY, false, null, null, "stale prompt", 50,
            AiCoachingReportDocument.WorkoutMetricsSnapshot.fromEvent(sampleEvent()),
            fixedNow.minusSeconds(600)
        );
        var newerNote = AthleteContextDocument.create(
            userA, workoutId, ReplyChannel.PWA, null,
            "Slept 5h, knee hurts", AthleteContextExtractor.extract("Slept 5h, knee hurts"),
            fixedNow.minusSeconds(60)
        );

        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.of(olderReport));
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of(newerNote));
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(historicalWorkoutTime)))
            .thenReturn(List.of(olderReport));
        when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AiCoachingReportDocument refreshed = pipelineService.getPromptPack(userA, workoutId);

        assertThat(refreshed.portablePromptPackMarkdown()).contains("pain=knee");
        assertThat(refreshed.workoutStartedAt()).isEqualTo(historicalWorkoutTime);
        assertThat(refreshed.generatedAt()).isEqualTo(fixedNow);
    }

    @Test
    @DisplayName("getReport & getPromptPack: cross-tenant lookup returns 404 Not Found")
    void crossTenantAccess_returns404() {
        when(reportRepository.findByUserIdAndWorkoutId(userB, workoutId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> pipelineService.getReport(userB, workoutId))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> pipelineService.getPromptPack(userB, workoutId))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> pipelineService.generateReview(userB, workoutId))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("generateReview: runs LLM on already-synced workout and updates report while preserving id and workoutStartedAt")
    void generateReview_configuredProvider_persistsAnalysisAndClearsFallback() {
        Instant historicalWorkoutTime = Instant.parse("2026-11-08T10:00:00Z");
        var existing = AiCoachingReportDocument.createOrReplace(
            "rep_existing", userA, workoutId, "hevy_w_1", historicalWorkoutTime,
            AiProviderType.PROMPT_PACK_ONLY, true, "Previous outage", null, "old pack", 100,
            AiCoachingReportDocument.WorkoutMetricsSnapshot.fromEvent(sampleEvent()),
            fixedNow.minusSeconds(600)
        );
        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.of(existing));
        when(settingsService.resolveActiveConfig()).thenReturn(Optional.of(
            new ActiveLlmConfig(AiProviderType.GEMINI, "https://generativelanguage.googleapis.com/v1beta/openai/", "gemini-3.5-flash-lite", "key")
        ));
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(historicalWorkoutTime)))
            .thenReturn(List.of(existing));
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of());
        when(llmProviderPort.generateCoachingAnalysis(any(), any(), any())).thenReturn("## Verdict\nStrong session.");
        when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AiCoachingReportDocument updated = pipelineService.generateReview(userA, workoutId);

        assertThat(updated.id()).isEqualTo("rep_existing");
        assertThat(updated.workoutStartedAt()).isEqualTo(historicalWorkoutTime);
        assertThat(updated.modelProvider()).isEqualTo(AiProviderType.GEMINI);
        assertThat(updated.fallbackUsed()).isFalse();
        assertThat(updated.fallbackReason()).isNull();
        assertThat(updated.analysisMarkdown()).isEqualTo("## Verdict\nStrong session.");
    }

    @Test
    @DisplayName("generateReview: returns 409 Conflict when AI is off, 502 on LLM failure, and 503 on open circuit breaker")
    void generateReview_offOrUnavailable_throwsExpectedStatusWithoutMutatingReport() {
        var existing = AiCoachingReportDocument.createOrReplace(
            "rep_existing", userA, workoutId, "hevy_w_1", workoutStartedAt,
            AiProviderType.PROMPT_PACK_ONLY, false, null, null, "pack", 100,
            AiCoachingReportDocument.WorkoutMetricsSnapshot.fromEvent(sampleEvent()),
            fixedNow.minusSeconds(600)
        );
        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.of(existing));

        when(settingsService.resolveActiveConfig()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> pipelineService.generateReview(userA, workoutId))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        when(settingsService.resolveActiveConfig()).thenReturn(Optional.of(
            new ActiveLlmConfig(AiProviderType.OPENAI, "https://api.openai.com/v1", "gpt-4o-mini", "sk")
        ));
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(workoutStartedAt)))
            .thenReturn(List.of(existing));
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of());

        when(llmProviderPort.generateCoachingAnalysis(any(), any(), any()))
            .thenThrow(
                new LlmInvocationException("Bad API key", false),
                CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("llmApi"))
            );
        assertThatThrownBy(() -> pipelineService.generateReview(userA, workoutId))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(() -> pipelineService.generateReview(userA, workoutId))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        verify(reportRepository, never()).save(any());
    }

    @Test
    @DisplayName("processWorkoutAnalyzed: autoGenerateReview=false saves Prompt Pack without calling LLM or sending notifications")
    void process_autoGenerateReviewFalse_skipsLlmAndNotification() {
        var silentEvent = new WorkoutAnalyzedEvent(
            userA, workoutId, "hevy_hist_1",
            "Old Push", null, workoutStartedAt, null,
            6000.0, AcwrZone.SWEET_SPOT, 1.0, 6000.0, 6000.0,
            sampleEvent().exercises(), sampleEvent().anomalies(),
            List.of(), List.of(), null, false
        );
        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.empty());
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of());
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(workoutStartedAt)))
            .thenReturn(List.of());
        when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AiCoachingReportDocument result = pipelineService.processWorkoutAnalyzed(silentEvent);

        assertThat(result.modelProvider()).isEqualTo(AiProviderType.PROMPT_PACK_ONLY);
        assertThat(result.analysisMarkdown()).isNull();
        assertThat(result.portablePromptPackMarkdown()).isNotBlank();
        verifyNoInteractions(llmProviderPort, coachEventPublisher);
    }

    @Test
    @DisplayName("chatOnWorkout & clearWorkoutChat: sends workout-grounded turns and persists conversation")
    void chatOnWorkout_persistsConversationAndClearsCleanly() {
        var existing = AiCoachingReportDocument.createOrReplace(
            "rep_chat", userA, workoutId, "hevy_w_1", workoutStartedAt,
            AiProviderType.GEMINI, false, null, "## Session Verdict\nGood push.", "pack", 100,
            AiCoachingReportDocument.WorkoutMetricsSnapshot.fromEvent(sampleEvent()),
            fixedNow.minusSeconds(600)
        );
        when(reportRepository.findByUserIdAndWorkoutId(userA, workoutId)).thenReturn(Optional.of(existing));
        when(settingsService.resolveActiveConfig()).thenReturn(Optional.of(
            new ActiveLlmConfig(AiProviderType.GEMINI, "https://generativelanguage.googleapis.com/v1beta/openai/", "gemini-3.5-flash-lite", "key")
        ));
        when(reportRepository.findReportsForVolumeWindow(eq(userA), any(), eq(workoutStartedAt)))
            .thenReturn(List.of(existing));
        when(contextService.getRecentContext(eq(userA), anyInt())).thenReturn(List.of());
        when(llmProviderPort.generateChatReply(any(), any(), any())).thenReturn("Stay at 150 kg for 6–8 reps next week.");
        when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AiCoachingReportDocument updated = pipelineService.chatOnWorkout(userA, workoutId, "What should I lift next week?");

        assertThat(updated.safeConversation()).hasSize(2);
        assertThat(updated.safeConversation().get(0).role()).isEqualTo("user");
        assertThat(updated.safeConversation().get(0).content()).isEqualTo("What should I lift next week?");
        assertThat(updated.safeConversation().get(1).role()).isEqualTo("assistant");
        assertThat(updated.safeConversation().get(1).content()).isEqualTo("Stay at 150 kg for 6–8 reps next week.");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<LlmProviderPort.ChatTurn>> turnsCaptor = ArgumentCaptor.forClass(List.class);
        verify(llmProviderPort).generateChatReply(any(), eq(PromptPackGenerator.CHAT_SYSTEM_PROMPT), turnsCaptor.capture());
        assertThat(turnsCaptor.getValue().getFirst().content()).contains("Current Session Review").contains("Good push.");
        assertThat(turnsCaptor.getValue().getLast().content()).isEqualTo("What should I lift next week?");

        AiCoachingReportDocument cleared = pipelineService.clearWorkoutChat(userA, workoutId);
        assertThat(cleared.safeConversation()).isEmpty();
    }
}
