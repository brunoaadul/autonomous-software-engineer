package com.ase.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record GitPullRequestMergeRequest(
        @NotBlank @Size(max = 64) String reviewToken,
        @NotBlank @Pattern(regexp = "merge|squash|rebase") String method) {
}
