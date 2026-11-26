package com.barbellic.shared.event;

import java.util.UUID;

/**
 * In-process synchronous domain event published when an authenticated user resets their
 * training data to perform a clean re-import. Each owning module deletes only its own
 * tenant-scoped data while preserving the user's Barbellic account and linked connections.
 */
public record UserTrainingDataClearedEvent(
    UUID userId,
    boolean includePersonalLogs
) {}
