package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectCommandService;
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
@RequestMapping("/api/v1/projects/{projectId}/tasks/{taskId}/commands")
public class ProjectCommandController {

    private final ProjectCommandService projectCommandService;

    public ProjectCommandController(ProjectCommandService projectCommandService) {
        this.projectCommandService = projectCommandService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectCommandExecutionResponse start(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @Valid @RequestBody StartProjectCommandRequest request) {
        return projectCommandService.start(principal.accountId(), projectId, taskId, request);
    }

    @GetMapping
    public List<ProjectCommandExecutionResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        return projectCommandService.list(principal.accountId(), projectId, taskId);
    }

    @GetMapping("/{executionId}")
    public ProjectCommandExecutionResponse get(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @PathVariable UUID executionId) {
        return projectCommandService.get(principal.accountId(), projectId, taskId, executionId);
    }

    @PutMapping("/{executionId}/cancel")
    public ProjectCommandExecutionResponse cancel(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @PathVariable UUID executionId) {
        return projectCommandService.cancel(principal.accountId(), projectId, taskId, executionId);
    }
}
