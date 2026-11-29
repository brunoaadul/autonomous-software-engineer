package com.ase.api;

import jakarta.validation.constraints.Size;

public record AdminProviderUpdateRequest(
        @Size(max = 2000) String baseUrl,
        @Size(max = 200) String model,
        @Size(max = 100) String apiVersion,
        @Size(max = 4096) String apiKey,
        boolean enabled,
        boolean active,
        boolean clearApiKey) {
}
