package com.ase.api;

public record GitPullRequestReviewResponse(
        int number,
        String title,
        String body,
        String url,
        String state,
        String headBranch,
        String headSha,
        String baseBranch,
        String diff,
        String reviewToken) {
}
