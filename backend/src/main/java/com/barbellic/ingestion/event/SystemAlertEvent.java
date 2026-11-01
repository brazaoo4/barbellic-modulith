package com.barbellic.ingestion.event;

import org.springframework.modulith.events.Externalized;

import java.time.Instant;
import java.util.UUID;

@Externalized("hevy.system.alert::#{#this.userId().toString()}")
public record SystemAlertEvent(
   UUID userId,
   String alertCode,
   String message,
   Instant occurredAt
) {}
