package com.ase.api;

import com.ase.domain.ProjectTestFramework;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StartProjectTestRunRequest(
        @NotNull ProjectTestFramework framework,
        @Size(max = 1024) String workingDirectory,
        @Min(1) @Max(300) int timeoutSeconds) {
}
