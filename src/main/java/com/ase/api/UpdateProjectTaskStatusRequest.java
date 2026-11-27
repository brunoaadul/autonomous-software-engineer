package com.ase.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateProjectTaskStatusRequest(
        @NotNull TaskStatusAction action,
        @Size(max = 2000) String reason) {
}
