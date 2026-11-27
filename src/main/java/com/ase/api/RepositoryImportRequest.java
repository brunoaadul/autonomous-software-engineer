package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RepositoryImportRequest(
        @NotBlank @Size(max = 2048) String repositoryUrl) {
}
