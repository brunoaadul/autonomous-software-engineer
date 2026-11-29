package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectTaskService;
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
@RequestMapping("/api/v1/projects/{projectId}/tasks")
public class ProjectTaskController {

    private final ProjectTaskService projectTaskService;

    public ProjectTaskController(ProjectTaskService projectTaskService) {
        this.projectTaskService = projectTaskService;
    }

    @GetMapping
    public List<ProjectTaskResponse> listTasks(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return projectTaskService.list(principal.accountId(), projectId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectTaskResponse submitTask(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody SubmitProjectTaskRequest request) {
        return projectTaskService.submit(principal.accountId(), projectId, request);
    }

    @PutMapping("/{taskId}/clarifications")
    public ProjectTaskResponse answerClarifications(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @Valid @RequestBody AnswerProjectTaskClarificationsRequest request) {
        return projectTaskService.answerClarifications(
                principal.accountId(),
                projectId,
                taskId,
                request);
    }

    @PutMapping("/{taskId}/review")
    public ProjectTaskResponse reviewTask(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @Valid @RequestBody ReviewProjectTaskRequest request) {
        return projectTaskService.review(
                principal.accountId(),
                projectId,
                taskId,
                request);
    }

    @PutMapping("/{taskId}/status")
    public ProjectTaskResponse updateTaskStatus(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @Valid @RequestBody UpdateProjectTaskStatusRequest request) {
        return projectTaskService.updateStatus(
                principal.accountId(),
                projectId,
                taskId,
                request);
    }

    @GetMapping("/{taskId}/history")
    public List<ProjectTaskStatusEventResponse> getTaskHistory(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        return projectTaskService.history(principal.accountId(), projectId, taskId);
    }

    @GetMapping("/{taskId}/roadmap")
    public List<ProjectRoadmapStepResponse> getRoadmap(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        return projectTaskService.roadmap(principal.accountId(), projectId, taskId);
    }

    @PutMapping("/{taskId}/roadmap/{stepId}/status")
    public ProjectRoadmapStepResponse updateRoadmapStep(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID taskId,
            @PathVariable UUID stepId,
            @Valid @RequestBody UpdateProjectRoadmapStepRequest request) {
        return projectTaskService.updateRoadmapStep(
                principal.accountId(),
                projectId,
                taskId,
                stepId,
                request);
    }
}
