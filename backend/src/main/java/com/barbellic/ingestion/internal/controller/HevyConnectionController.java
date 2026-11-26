package com.barbellic.ingestion.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import com.barbellic.ingestion.internal.service.ConnectionService;
import com.barbellic.ingestion.internal.service.HevyReauthRequiredException;
import com.barbellic.ingestion.internal.service.HevySyncCoordinator;
import com.barbellic.ingestion.internal.service.HevySyncService;
import com.barbellic.ingestion.internal.service.HevyUpstreamUnavailableException;
import com.barbellic.ingestion.internal.strategy.CsvImportAuth;
import com.barbellic.ingestion.internal.strategy.HevyAuthStrategy;
import com.barbellic.ingestion.internal.strategy.OAuthCredentialAuth;
import com.barbellic.ingestion.internal.strategy.ProApiKeyAuth;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/connections/hevy")
public class HevyConnectionController {

    private final ConnectionService connectionService;
    private final HevySyncCoordinator hevySyncCoordinator;

    public HevyConnectionController(
        ConnectionService connectionService,
        HevySyncCoordinator hevySyncCoordinator
    ) {
        this.connectionService = connectionService;
        this.hevySyncCoordinator = hevySyncCoordinator;
    }

    public record LinkHevyRequest(
        AuthType authType,
        String email,
        String password,
        String apiKey
    ){}
    public record ConnectionStatusResponse(
        ConnectionStatus status,
        @Nullable AuthType authType,
        @Nullable Instant lastSyncedAt,
        @Nullable String errorMessage
    ){
        public static ConnectionStatusResponse fromConnection(HevyConnection conn) {
            return new ConnectionStatusResponse(
                conn.getConnectionStatus(),
                conn.getAuthType(),
                conn.getLastSyncedAt(),
                conn.getErrorMessage()
            );
        }

        public static ConnectionStatusResponse disconnected() {
            return new ConnectionStatusResponse(ConnectionStatus.DISCONNECTED, null, null, null);
        }
    }

    @PostMapping
    public ResponseEntity<ConnectionStatusResponse> linkAccount(
        @CurrentUser AuthenticatedUser currentUser,
        @RequestBody LinkHevyRequest request
    ) {
        if (request == null || request.authType() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "authType is required");
        }
        HevyAuthStrategy strategy = switch (request.authType()) {
            case OAUTH_CREDENTIALS -> new OAuthCredentialAuth(request.email(), request.password());
            case PRO_API_KEY -> new ProApiKeyAuth(request.apiKey());
            case CSV_IMPORT -> new CsvImportAuth(null);
        };
        connectionService.linkAccount(currentUser.userId(), strategy);

        return ResponseEntity.ok(
            connectionService.getConnection(currentUser.userId())
                .map(ConnectionStatusResponse::fromConnection)
                .orElseGet(() -> new ConnectionStatusResponse(ConnectionStatus.CONNECTED, request.authType(), null, null))
        );
    }

    @GetMapping("/status")
    public ResponseEntity<ConnectionStatusResponse> getStatus(
        @CurrentUser AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(
            connectionService.getConnection(currentUser.userId())
                .map(ConnectionStatusResponse::fromConnection)
                .orElseGet(ConnectionStatusResponse::disconnected)
        );
    }

    @PostMapping("/sync")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<HevySyncService.SyncResult> syncWorkouts(
        @CurrentUser AuthenticatedUser user
    ) {
        try {
            HevySyncService.SyncResult result = hevySyncCoordinator.syncUserWorkouts(user.userId());
            return ResponseEntity.ok(result);
        } catch (HevyReauthRequiredException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hevy session expired. Please reconnect Hevy in Settings.", ex);
        } catch (HevyUpstreamUnavailableException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), ex);
        }
    }

    @DeleteMapping
    public ResponseEntity<Void> unlinkAccount(
        @CurrentUser AuthenticatedUser currentUser
    ) {
        connectionService.unlink(currentUser.userId());
        return ResponseEntity.noContent().build();
    }
}
