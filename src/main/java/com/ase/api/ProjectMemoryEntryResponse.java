package com.ase.api;

import java.time.Instant;
import java.util.UUID;

public record ProjectMemoryEntryResponse(
        UUID id,
        String title,
        String content,
        Instant createdAt) {
}
