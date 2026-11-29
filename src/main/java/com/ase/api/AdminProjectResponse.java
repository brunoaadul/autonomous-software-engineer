package com.ase.api;

import java.time.Instant;
import java.util.UUID;

public record AdminProjectResponse(
        UUID projectId,
        String name,
        String ownerEmail,
        String repositoryUrl,
        Instant createdAt) {
}
