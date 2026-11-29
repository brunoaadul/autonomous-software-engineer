package com.ase.api;

import com.ase.domain.ProjectEngineeringRunStatus;

import java.time.Instant;
import java.util.UUID;

public record ProjectEngineeringRunResponse(
        UUID id,
        String runType,
        ProjectEngineeringRunStatus status,
        int attemptCount,
        String summary,
        String verificationOutput,
        Instant startedAt,
        Instant completedAt) {
}
