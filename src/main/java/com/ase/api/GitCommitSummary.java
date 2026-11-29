package com.ase.api;

import java.time.Instant;

public record GitCommitSummary(
        String hash,
        String author,
        Instant committedAt,
        String subject) {
}
