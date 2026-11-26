package com.barbellic;

import com.barbellic.coach.internal.repository.AiCoachingReportRepository;
import com.barbellic.ingestion.event.SetType;
import com.barbellic.ingestion.event.WorkoutSyncedEvent;
import com.barbellic.progression.internal.repository.ExerciseProgressionStateRepository;
import com.barbellic.progression.internal.repository.ExerciseTemplateRepository;
import com.barbellic.progression.internal.repository.WorkoutRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class KafkaEventPipelineIntegrationTest {

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private WorkoutRepository workoutRepository;

    @Autowired
    private ExerciseProgressionStateRepository stateRepository;

    @Autowired
    private ExerciseTemplateRepository templateRepository;

    @Autowired
    private AiCoachingReportRepository reportRepository;

    @BeforeEach
    void cleanUp() {
        reportRepository.deleteAll();
        stateRepository.deleteAll();
        workoutRepository.deleteAll();
        templateRepository.deleteAll();
    }

    @Test
    @DisplayName("Externalized WorkoutSyncedEvent flows through Kafka to progression and coach without deserialization failure")
    void externalizedWorkoutSyncedFlowsThroughKafkaToProgressionAndCoach() throws Exception {
        UUID userId = UUID.randomUUID();
        String hevyWorkoutId = "hevy-kafka-" + UUID.randomUUID();
        Instant now = Instant.now();

        WorkoutSyncedEvent event = new WorkoutSyncedEvent(
            userId,
            hevyWorkoutId,
            "Kafka Pipeline Push",
            now.minusSeconds(3600),
            now,
            List.of(
                new WorkoutSyncedEvent.SetData(
                    0,
                    "Barbell Bench Press",
                    "tpl-bench",
                    0,
                    SetType.NORMAL,
                    100.0,
                    5,
                    8.0,
                    null,
                    null
                )
            )
        );

        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(event));

        awaitTrue(
            () -> workoutRepository.findByUserIdAndHevyWorkoutId(userId, hevyWorkoutId).isPresent(),
            Duration.ofSeconds(20),
            "WorkoutSyncedConsumer should persist the workout from Kafka"
        );

        UUID workoutId = workoutRepository.findByUserIdAndHevyWorkoutId(userId, hevyWorkoutId)
            .orElseThrow()
            .getId();

        awaitTrue(
            () -> reportRepository.findByUserIdAndWorkoutId(userId, workoutId).isPresent(),
            Duration.ofSeconds(20),
            "WorkoutAnalyzedConsumer should generate a coaching report / Prompt Pack from Kafka"
        );

        var report = reportRepository.findByUserIdAndWorkoutId(userId, workoutId).orElseThrow();
        assertThat(report.portablePromptPackMarkdown())
            .contains("Kafka Pipeline Push")
            .contains("Barbell Bench Press")
            .contains("100.0 kg × 5 reps")
            .contains("RPE 8.0");
    }

    private static void awaitTrue(BooleanSupplier condition, Duration timeout, String message) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(150);
        }
        assertThat(condition.getAsBoolean()).as(message).isTrue();
    }
}
