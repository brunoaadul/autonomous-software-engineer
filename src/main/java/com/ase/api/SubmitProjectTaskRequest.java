package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SubmitProjectTaskRequest(
        @NotBlank @Size(max = 10000) String description) {
}
