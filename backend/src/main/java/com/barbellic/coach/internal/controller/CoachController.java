package com.barbellic.coach.internal.controller;

import com.barbellic.coach.internal.domain.AiCoachingReportDocument;
import com.barbellic.coach.internal.domain.AthleteContextDocument;
import com.barbellic.coach.internal.dto.AthleteContextNoteResponse;
import com.barbellic.coach.internal.dto.CoachStatusResponse;
import com.barbellic.coach.internal.dto.CoachingReportResponse;
import com.barbellic.coach.internal.dto.CreateContextNoteRequest;
import com.barbellic.coach.internal.dto.PromptPackResponse;
import com.barbellic.coach.internal.service.AiCoachSettingsService;
import com.barbellic.coach.internal.service.AthleteContextService;
import com.barbellic.coach.internal.service.CoachPipelineService;
import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/coach")
public class CoachController {

    public record CoachChatRequest(@org.jspecify.annotations.Nullable String message) {}

    private final CoachPipelineService pipelineService;
    private final AthleteContextService contextService;
    private final AiCoachSettingsService settingsService;

    public CoachController(
        CoachPipelineService pipelineService,
        AthleteContextService contextService,
        AiCoachSettingsService settingsService
    ) {
        this.pipelineService = pipelineService;
        this.contextService = contextService;
        this.settingsService = settingsService;
    }

    @GetMapping("/status")
    public ResponseEntity<CoachStatusResponse> getCoachStatus(@CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(CoachStatusResponse.fromView(settingsService.getEffectiveSettingsView()));
    }

    @GetMapping("/workouts/{workoutId}/prompt-pack")
    public ResponseEntity<PromptPackResponse> getPromptPack(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID workoutId
    ) {
        AiCoachingReportDocument report = pipelineService.getPromptPack(user.userId(), workoutId);
        return ResponseEntity.ok(new PromptPackResponse(
            report.workoutId(),
            report.portablePromptPackMarkdown(),
            report.estimatedPromptTokens(),
            report.generatedAt()
        ));
    }

    @GetMapping("/workouts/{workoutId}/report")
    public ResponseEntity<CoachingReportResponse> getReport(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID workoutId
    ) {
        AiCoachingReportDocument report = pipelineService.getReport(user.userId(), workoutId);
        return ResponseEntity.ok(CoachingReportResponse.fromDocument(report));
    }

    @PostMapping("/workouts/{workoutId}/review")
    public ResponseEntity<CoachingReportResponse> generateReview(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID workoutId
    ) {
        AiCoachingReportDocument report = pipelineService.generateReview(user.userId(), workoutId);
        return ResponseEntity.ok(CoachingReportResponse.fromDocument(report));
    }

    @PostMapping("/workouts/{workoutId}/chat")
    public ResponseEntity<CoachingReportResponse> chatOnWorkout(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID workoutId,
        @RequestBody CoachChatRequest request
    ) {
        if (request == null || request.message() == null || request.message().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message is required");
        }
        AiCoachingReportDocument report = pipelineService.chatOnWorkout(user.userId(), workoutId, request.message());
        return ResponseEntity.ok(CoachingReportResponse.fromDocument(report));
    }

    @DeleteMapping("/workouts/{workoutId}/chat")
    public ResponseEntity<Void> clearWorkoutChat(
        @CurrentUser AuthenticatedUser user,
        @PathVariable UUID workoutId
    ) {
        pipelineService.clearWorkoutChat(user.userId(), workoutId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/context")
    public ResponseEntity<AthleteContextNoteResponse> createContextNote(
        @CurrentUser AuthenticatedUser user,
        @RequestBody CreateContextNoteRequest request
    ) {
        if (request == null || request.text() == null || request.text().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "text is required");
        }
        AthleteContextDocument saved = contextService.recordPwaNote(
            user.userId(),
            request.text(),
            request.relatedWorkoutId()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(AthleteContextNoteResponse.fromDocument(saved));
    }

    @GetMapping("/context")
    public ResponseEntity<List<AthleteContextNoteResponse>> listRecentContext(
        @CurrentUser AuthenticatedUser user,
        @RequestParam(name = "days", defaultValue = "14") int days
    ) {
        List<AthleteContextNoteResponse> notes = contextService.getRecentContext(user.userId(), days).stream()
            .map(AthleteContextNoteResponse::fromDocument)
            .toList();
        return ResponseEntity.ok(notes);
    }
}
