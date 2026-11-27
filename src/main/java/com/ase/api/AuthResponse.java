package com.ase.api;

import java.time.Instant;
import java.util.UUID;

public record AuthResponse(
        UUID accountId,
        String email,
        String accessToken,
        String tokenType,
        Instant expiresAt) {
}
