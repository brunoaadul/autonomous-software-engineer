package com.ase.api;

import com.ase.domain.TaskStatus;

import java.time.Instant;
import java.util.UUID;

public record ProjectTaskStatusEventResponse(
        UUID id,
        TaskStatus fromStatus,
        TaskStatus toStatus,
        String reason,
        Instant createdAt) {
}
