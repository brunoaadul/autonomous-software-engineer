package com.ase.api;

import com.ase.domain.ProjectRoadmapStepStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateProjectRoadmapStepRequest(
        @NotNull ProjectRoadmapStepStatus status,
        @Size(max = 2000) String reason) {
}
