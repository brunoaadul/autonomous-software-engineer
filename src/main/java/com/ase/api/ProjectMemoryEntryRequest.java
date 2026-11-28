package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProjectMemoryEntryRequest(
        @NotBlank @Size(max = 120) String title,
        @NotBlank @Size(max = 4000) String content) {
}
