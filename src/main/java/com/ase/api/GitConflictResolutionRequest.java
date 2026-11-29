package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GitConflictResolutionRequest(
        @NotBlank @Size(max = 1024) String path,
        @Size(max = 500000) String content) {
}
