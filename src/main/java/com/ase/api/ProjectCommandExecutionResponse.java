package com.ase.api;

import com.ase.domain.CommandExecutionStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProjectCommandExecutionResponse(
        UUID id,
        UUID taskId,
        String executable,
        List<String> arguments,
        CommandExecutionStatus status,
        Integer exitCode,
        String stdout,
        String stderr,
        int timeoutSeconds,
        Instant startedAt,
        Instant completedAt) {
}
