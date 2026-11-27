package com.ase.application;

import com.ase.api.ProjectTaskResponse;
import com.ase.api.SubmitProjectTaskRequest;
import com.ase.domain.Project;
import com.ase.domain.ProjectTask;
import com.ase.infrastructure.ProjectRepository;
import com.ase.infrastructure.ProjectTaskRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ProjectTaskService {

    private final ProjectRepository projectRepository;
    private final ProjectTaskRepository projectTaskRepository;

    public ProjectTaskService(
            ProjectRepository projectRepository,
            ProjectTaskRepository projectTaskRepository) {
        this.projectRepository = projectRepository;
        this.projectTaskRepository = projectTaskRepository;
    }

    @Transactional
    public ProjectTaskResponse submit(UUID accountId, UUID projectId, SubmitProjectTaskRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectTask task = projectTaskRepository.save(new ProjectTask(project, request.description().trim()));
        return toResponse(task);
    }

    @Transactional(readOnly = true)
    public List<ProjectTaskResponse> list(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        return projectTaskRepository.findAllByProjectIdOrderByCreatedAtDesc(projectId)
                .stream()
                .map(ProjectTaskService::toResponse)
                .toList();
    }

    private Project findOwnedProject(UUID accountId, UUID projectId) {
        return projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found."));
    }

    private static ProjectTaskResponse toResponse(ProjectTask task) {
        return new ProjectTaskResponse(
                task.getId(),
                task.getDescription(),
                task.getStatus(),
                task.getCreatedAt());
    }
}
