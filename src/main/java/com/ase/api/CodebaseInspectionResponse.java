package com.ase.api;

import java.time.Instant;
import java.util.UUID;

public record CodebaseInspectionResponse(
        UUID projectId,
        String repositoryUrl,
        String repositoryRevision,
        String summary,
        Instant inspectedAt) {
}
