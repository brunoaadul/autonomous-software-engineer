package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectExecutionHistoryService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class ProjectExecutionHistoryController {

    private final ProjectExecutionHistoryService historyService;

    public ProjectExecutionHistoryController(ProjectExecutionHistoryService historyService) {
        this.historyService = historyService;
    }

    @GetMapping("/tasks/{taskId}/execution-history")
    public List<ProjectExecutionEventResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        return historyService.list(principal.accountId(), projectId, taskId);
    }

    @GetMapping("/execution-history")
    public List<ProjectExecutionEventResponse> listProject(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return historyService.listProject(principal.accountId(), projectId);
    }
}
