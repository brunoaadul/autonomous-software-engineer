package com.ase.api;

import com.ase.domain.TaskStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProjectTaskResponse(
        UUID id,
        String description,
        TaskStatus status,
        String interpretation,
        List<String> clarifications,
        List<String> clarificationAnswers,
        List<String> implementationPlan,
        String reviewReason,
        Instant reviewedAt,
        Instant createdAt) {
}
