package com.ase.application;

import com.ase.api.ProjectTaskResponse;
import com.ase.api.ReviewDecision;
import com.ase.api.ReviewProjectTaskRequest;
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
    private final TaskInterpreter taskInterpreter;

    public ProjectTaskService(
            ProjectRepository projectRepository,
            ProjectTaskRepository projectTaskRepository,
            TaskInterpreter taskInterpreter) {
        this.projectRepository = projectRepository;
        this.projectTaskRepository = projectTaskRepository;
        this.taskInterpreter = taskInterpreter;
    }

    @Transactional
    public ProjectTaskResponse submit(UUID accountId, UUID projectId, SubmitProjectTaskRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        String description = request.description().trim();
        ProjectTask task = new ProjectTask(project, description);
        task.setInterpretation(taskInterpreter.interpretation(project, description));
        task.setClarifications(join(taskInterpreter.clarificationQuestions(description)));
        task.setImplementationPlan(join(taskInterpreter.implementationPlan(description)));
        task = projectTaskRepository.save(task);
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

    @Transactional
    public ProjectTaskResponse review(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            ReviewProjectTaskRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectTask task = projectTaskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Task not found."));
        if (!task.getProject().getId().equals(project.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found.");
        }
        if (task.getStatus() != com.ase.domain.TaskStatus.SUBMITTED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only submitted tasks can be reviewed.");
        }

        if (request.decision() == ReviewDecision.APPROVE) {
            task.approve();
        } else {
            String reason = request.reason() == null ? "" : request.reason().trim();
            if (reason.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "A rejection reason is required.");
            }
            task.reject(reason);
        }
        return toResponse(projectTaskRepository.save(task));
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
                task.getInterpretation(),
                split(task.getClarifications()),
                split(task.getImplementationPlan()),
                task.getReviewReason(),
                task.getReviewedAt(),
                task.getCreatedAt());
    }

    private static String join(List<String> values) {
        return String.join("\n", values);
    }

    private static List<String> split(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return List.of(value.split("\\r?\\n"));
    }
}
