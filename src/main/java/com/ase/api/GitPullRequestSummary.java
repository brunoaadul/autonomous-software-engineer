package com.ase.api;

public record GitPullRequestSummary(
        int number,
        String title,
        String url,
        String state,
        String headBranch,
        String baseBranch) {
}
