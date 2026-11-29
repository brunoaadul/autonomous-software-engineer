package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GitBranchRequest(
        @NotBlank @Size(max = 200) String name) {
}
