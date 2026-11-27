package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectProgressService;
import com.ase.application.ProjectService;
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
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectService projectService;
    private final ProjectProgressService projectProgressService;

    public ProjectController(ProjectService projectService, ProjectProgressService projectProgressService) {
        this.projectService = projectService;
        this.projectProgressService = projectProgressService;
    }

    @GetMapping
    public List<ProjectResponse> listProjects(@AuthenticationPrincipal AuthPrincipal principal) {
        return projectService.list(principal.accountId());
    }

    @GetMapping("/{projectId}/progress")
    public ProjectProgressResponse getProgress(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return projectProgressService.get(principal.accountId(), projectId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectResponse createProject(
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody CreateProjectRequest request) {
        return projectService.create(principal.accountId(), request);
    }
}
