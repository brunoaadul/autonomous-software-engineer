package com.ase.api;

import com.ase.domain.FileChangeAction;
import com.ase.domain.FileChangeStatus;

import java.time.Instant;
import java.util.UUID;

public record ProjectFileChangeResponse(
        UUID id,
        String path,
        FileChangeAction action,
        FileChangeStatus status,
        String previousContent,
        String proposedContent,
        String reason,
        Instant createdAt,
        Instant resolvedAt) {
}
