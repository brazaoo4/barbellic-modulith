package com.barbellic.ingestion.internal.client;

import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange(url = "https://api.hevyapp.com")
public interface HevyApiClient {
    public record HevyRefreshTokenRequest(
        @com.fasterxml.jackson.annotation.JsonProperty("refresh_token") String refreshToken
    ) {}
    public record HevyRefreshTokenResponse(
        @com.fasterxml.jackson.annotation.JsonProperty("access_token") String accessToken,
        @com.fasterxml.jackson.annotation.JsonProperty("refresh_token") String refreshToken
    ) {}

    // Official Developer Pro API
    @GetExchange("/v1/workouts")
    HevyProWorkoutsResponse getWorkoutsPro(
        @RequestHeader("api-key") String apiKey,
        @RequestParam(name = "since", required = false) String since,
        @RequestParam(name = "page", defaultValue = "1") int page,
        @RequestParam(name = "pageSize", defaultValue = "10") int pageSize
    );

    // Free Web API: User Profile
    @GetExchange("/user/account")
    HevyWebAccountResponse getAccountWeb(
        @RequestHeader("Authorization") String bearerToken,
        @RequestHeader("x-api-key") String webApiKey
    );

    // Free Web API: Paginated Workouts
    @GetExchange("/user_workouts_paged")
    HevyWebWorkoutsResponse getWorkoutsWeb(
        @RequestHeader("Authorization") String bearerToken,
        @RequestHeader("x-api-key") String webApiKey,
        @RequestParam("username") String username,
        @RequestParam(name = "offset", defaultValue = "0") int offset
    );

    // Free Web API: Refresh token (matches Hevy Web auth2.0 endpoint: POST /auth/refresh_token)
    @PostExchange("/auth/refresh_token")
    HevyRefreshTokenResponse refreshWebToken(
        @RequestHeader(value = "Authorization", required = false) String bearerToken,
        @RequestHeader("x-api-key") String webApiKey,
        @RequestHeader("Hevy-Platform") String platform,
        @RequestHeader("x-client-time") String clientTime,
        @RequestBody HevyRefreshTokenRequest request
    );
}
