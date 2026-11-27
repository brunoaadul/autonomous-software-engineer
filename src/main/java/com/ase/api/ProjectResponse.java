package com.ase.api;

import java.time.Instant;
import java.util.UUID;

public record ProjectResponse(
        UUID id,
        String name,
        String description,
        String objective,
        Instant createdAt) {
}
