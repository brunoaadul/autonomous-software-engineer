package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectTestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tasks/{taskId}/test-runs")
public class ProjectTestController {

    private final ProjectTestService projectTestService;

    public ProjectTestController(ProjectTestService projectTestService) {
        this.projectTestService = projectTestService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectTestRunResponse start(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @Valid @RequestBody StartProjectTestRunRequest request) {
        return projectTestService.start(principal.accountId(), projectId, taskId, request);
    }

    @GetMapping
    public List<ProjectTestRunResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        return projectTestService.list(principal.accountId(), projectId, taskId);
    }

    @GetMapping("/{runId}")
    public ProjectTestRunResponse get(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @PathVariable UUID runId) {
        return projectTestService.get(principal.accountId(), projectId, taskId, runId);
    }

    @PutMapping("/{runId}/cancel")
    public ProjectTestRunResponse cancel(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @PathVariable UUID runId) {
        return projectTestService.cancel(principal.accountId(), projectId, taskId, runId);
    }
}
