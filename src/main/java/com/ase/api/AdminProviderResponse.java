package com.ase.api;

import java.time.Instant;

public record AdminProviderResponse(
        String provider,
        String displayName,
        String baseUrl,
        String model,
        String apiVersion,
        boolean enabled,
        boolean active,
        boolean credentialConfigured,
        Instant updatedAt) {
}
