package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectEngineeringService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/tasks/{taskId}")
public class ProjectEngineeringController {

    private final ProjectEngineeringService engineeringService;

    public ProjectEngineeringController(ProjectEngineeringService engineeringService) {
        this.engineeringService = engineeringService;
    }

    @PostMapping("/implementation-runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ProjectEngineeringRunResponse startImplementation(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        return engineeringService.startImplementation(principal.accountId(), projectId, taskId);
    }

    @PostMapping("/acceptance-test-runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ProjectEngineeringRunResponse startTestGeneration(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        return engineeringService.startTestGeneration(principal.accountId(), projectId, taskId);
    }

    @PostMapping("/diagnostic-runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ProjectEngineeringRunResponse startDiagnosis(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @Valid @RequestBody DiagnosticRequest request) {
        return engineeringService.startDiagnosis(principal.accountId(), projectId, taskId, request);
    }

    @GetMapping("/engineering-runs")
    public List<ProjectEngineeringRunResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        return engineeringService.list(principal.accountId(), projectId, taskId);
    }

    @GetMapping("/engineering-runs/{runId}")
    public ProjectEngineeringRunResponse get(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @PathVariable UUID runId) {
        return engineeringService.get(principal.accountId(), projectId, taskId, runId);
    }
}
