package com.ase.api;

import com.ase.domain.ProjectRoadmapStepStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProjectRoadmapStepResponse(
        UUID id,
        UUID taskId,
        int sequenceNumber,
        String description,
        TaskPriority priority,
        int estimatedHours,
        ProjectRoadmapStepStatus status,
        List<Integer> dependsOn,
        boolean ready,
        String statusReason,
        Instant createdAt,
        Instant updatedAt,
        Instant startedAt,
        Instant completedAt) {
}
