package com.ase.api;

import com.ase.domain.TaskStatus;

import java.time.Instant;
import java.util.UUID;

public record ProjectTaskResponse(
        UUID id,
        String description,
        TaskStatus status,
        Instant createdAt) {
}
