package com.ase.api;

import java.util.List;

public record ImplementationTaskResponse(
        int id,
        String description,
        TaskPriority priority,
        List<Integer> dependsOn) {
}
