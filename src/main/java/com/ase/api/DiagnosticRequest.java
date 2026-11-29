package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DiagnosticRequest(
        @NotBlank @Size(max = 2000) String issue,
        @NotBlank @Size(max = 12000) String logs) {
}
