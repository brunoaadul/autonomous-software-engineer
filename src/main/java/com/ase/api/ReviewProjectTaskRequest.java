package com.ase.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReviewProjectTaskRequest(
        @NotNull ReviewDecision decision,
        @Size(max = 2000) String reason) {
}
