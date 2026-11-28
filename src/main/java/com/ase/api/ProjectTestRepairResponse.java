package com.ase.api;

import com.ase.domain.ProjectTestRepairStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProjectTestRepairResponse(
        UUID id,
        UUID failedTestRunId,
        ProjectTestRepairStatus status,
        String diagnosis,
        String fixSummary,
        List<String> changedFiles,
        Integer verificationExitCode,
        String verificationOutput,
        Instant createdAt,
        Instant completedAt) {
}
