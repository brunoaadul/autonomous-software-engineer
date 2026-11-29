package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record GitCommitRequest(
        @NotEmpty @Size(max = 100) List<@NotBlank @Size(max = 1024) String> paths,
        @NotBlank @Size(max = 200) String message) {
}
