package com.barbellic.ingestion;

import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.poller.JitteredWorkoutPoller;
import com.barbellic.ingestion.internal.repository.HevyConnectionRepository;
import com.barbellic.ingestion.internal.service.HevySyncCoordinator;
import com.barbellic.ingestion.internal.service.HevySyncService;
import com.barbellic.ingestion.internal.service.HevyUpstreamUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JitteredWorkoutPollerTest {

    @Mock
    private HevyConnectionRepository hevyConnectionRepository;

    @Mock
    private HevySyncCoordinator hevySyncCoordinator;

    @Mock
    private TaskScheduler taskScheduler;

    private JitteredWorkoutPoller poller;

    @BeforeEach
    void setUp() {
        poller = new JitteredWorkoutPoller(hevyConnectionRepository, hevySyncCoordinator, taskScheduler);
    }

    @Test
    @DisplayName("pollWorkouts: schedules deferred poll cycle 15-240s ahead without blocking scheduler thread")
    void pollWorkouts_schedulesDeferredTaskWithoutBlocking() {
        Instant before = Instant.now();
        poller.pollWorkouts();
        Instant after = Instant.now();

        assertThat(Duration.between(before, after)).isLessThan(Duration.ofSeconds(1));

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Instant> timeCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(taskScheduler).schedule(taskCaptor.capture(), timeCaptor.capture());

        Instant scheduledTime = timeCaptor.getValue();
        assertThat(scheduledTime)
            .isAfterOrEqualTo(before.plusSeconds(15))
            .isBeforeOrEqualTo(after.plusSeconds(240));
        verifyNoInteractions(hevyConnectionRepository, hevySyncCoordinator);
    }

    @Test
    @DisplayName("scheduled poll cycle: syncs all CONNECTED users and continues when one user fails")
    void scheduledPollCycle_syncsConnectedUsersAndIsolatesFailures() {
        UUID user1 = UUID.randomUUID();
        UUID user2 = UUID.randomUUID();
        HevyConnection conn1 = new HevyConnection(user1, AuthType.OAUTH_CREDENTIALS, ConnectionStatus.CONNECTED, "h1");
        HevyConnection conn2 = new HevyConnection(user2, AuthType.PRO_API_KEY, ConnectionStatus.CONNECTED, "h2");

        when(hevyConnectionRepository.findByConnectionStatus(ConnectionStatus.CONNECTED))
            .thenReturn(List.of(conn1, conn2));
        when(hevySyncCoordinator.syncUserWorkouts(user1))
            .thenThrow(new HevyUpstreamUnavailableException("Hevy outage", new RuntimeException("503")));
        when(hevySyncCoordinator.syncUserWorkouts(user2))
            .thenReturn(new HevySyncService.SyncResult("SYNCED", 2, Instant.now()));

        poller.pollWorkouts();

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(taskScheduler).schedule(taskCaptor.capture(), any(Instant.class));

        taskCaptor.getValue().run();

        verify(hevySyncCoordinator).syncUserWorkouts(user1);
        verify(hevySyncCoordinator).syncUserWorkouts(user2);
    }
}
