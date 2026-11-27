package com.ase.api;

import java.util.UUID;

public record ProjectProgressResponse(
        UUID projectId,
        long totalTasks,
        long submittedTasks,
        long approvedTasks,
        long inProgressTasks,
        long blockedTasks,
        long completedTasks,
        long rejectedTasks,
        int completionPercent) {
}
