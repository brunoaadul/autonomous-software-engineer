package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GitPullRequestCreateRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 10000) String body,
        @NotBlank @Size(max = 200) String baseBranch) {
}
