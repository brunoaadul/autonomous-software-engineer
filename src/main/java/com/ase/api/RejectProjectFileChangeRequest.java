package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectProjectFileChangeRequest(
        @NotBlank @Size(max = 2000) String reason) {
}
