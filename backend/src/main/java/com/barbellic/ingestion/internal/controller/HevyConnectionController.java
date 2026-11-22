package com.barbellic.ingestion.internal.controller;

import com.barbellic.identity.AuthenticatedUser;
import com.barbellic.identity.CurrentUser;
import com.barbellic.ingestion.internal.domain.AuthType;
import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.service.ConnectionService;
import com.barbellic.ingestion.internal.service.HevySyncCoordinator;
import com.barbellic.ingestion.internal.service.HevySyncService;
import com.barbellic.ingestion.internal.strategy.CsvImportAuth;
import com.barbellic.ingestion.internal.strategy.HevyAuthStrategy;
import com.barbellic.ingestion.internal.strategy.OAuthCredentialAuth;
import com.barbellic.ingestion.internal.strategy.ProApiKeyAuth;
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
        ConnectionStatus status
    ){}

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

        return ResponseEntity.ok(new ConnectionStatusResponse(ConnectionStatus.CONNECTED));
    }

    @GetMapping("/status")
    public ResponseEntity<ConnectionStatusResponse> getStatus(
        @CurrentUser AuthenticatedUser currentUser
    ) {
        ConnectionStatus status = connectionService.getStatus(currentUser.userId());
        return ResponseEntity.ok(new ConnectionStatusResponse(status));
    }

    @PostMapping("/sync")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<HevySyncService.SyncResult> syncWorkouts(
        @CurrentUser AuthenticatedUser user
    ) {
        HevySyncService.SyncResult result = hevySyncCoordinator.syncUserWorkouts(user.userId());
        return ResponseEntity.ok(result);
    }

    @DeleteMapping
    public ResponseEntity<Void> unlinkAccount(
        @CurrentUser AuthenticatedUser currentUser
    ) {
        connectionService.unlink(currentUser.userId());
        return ResponseEntity.noContent().build();
    }
}
