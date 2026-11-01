package com.barbellic.ingestion.internal.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record HevyWebAccountResponse(
    String id,
    String username,
    String email
) {}
