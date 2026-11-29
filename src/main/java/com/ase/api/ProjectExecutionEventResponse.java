package com.ase.api;

import java.time.Instant;
import java.util.UUID;

public record ProjectExecutionEventResponse(
        UUID id,
        String eventType,
        String status,
        String summary,
        String relatedEntityType,
        UUID relatedEntityId,
        Instant createdAt) {
}
