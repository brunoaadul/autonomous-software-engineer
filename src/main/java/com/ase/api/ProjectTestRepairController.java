package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectTestRepairService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tasks/{taskId}/test-runs/{runId}/repairs")
public class ProjectTestRepairController {

    private final ProjectTestRepairService repairService;

    public ProjectTestRepairController(ProjectTestRepairService repairService) {
        this.repairService = repairService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ProjectTestRepairResponse start(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @PathVariable UUID runId) {
        return repairService.start(principal.accountId(), projectId, taskId, runId);
    }

    @GetMapping
    public List<ProjectTestRepairResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @PathVariable UUID runId) {
        return repairService.list(principal.accountId(), projectId, taskId, runId);
    }
}
