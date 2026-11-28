package com.ase.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record StartProjectCommandRequest(
        @NotBlank @Size(max = 64) String executable,
        @Size(max = 20) List<@Size(max = 2000) String> arguments,
        @Min(1) @Max(300) int timeoutSeconds) {
}
