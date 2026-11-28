package com.ase.api;

import com.ase.domain.ProjectTestFramework;
import com.ase.domain.ProjectTestRunStatus;

import java.time.Instant;
import java.util.UUID;

public record ProjectTestRunResponse(
        UUID id,
        UUID taskId,
        ProjectTestFramework framework,
        ProjectTestRunStatus status,
        Integer exitCode,
        Integer testCount,
        Integer failureCount,
        Integer errorCount,
        Integer skippedCount,
        String output,
        String workingDirectory,
        int timeoutSeconds,
        Instant startedAt,
        Instant completedAt) {
}
