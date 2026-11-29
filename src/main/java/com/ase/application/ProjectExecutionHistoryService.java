package com.ase.application;

import com.ase.api.ProjectExecutionEventResponse;
import com.ase.domain.Project;
import com.ase.domain.ProjectExecutionEvent;
import com.ase.domain.ProjectTask;
import com.ase.infrastructure.ProjectExecutionEventRepository;
import com.ase.infrastructure.ProjectRepository;
import com.ase.infrastructure.ProjectTaskRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ProjectExecutionHistoryService {

    private static final int MAX_SUMMARY_LENGTH = 8000;

    private final ProjectRepository projectRepository;
    private final ProjectTaskRepository taskRepository;
    private final ProjectExecutionEventRepository eventRepository;

    public ProjectExecutionHistoryService(
            ProjectRepository projectRepository,
            ProjectTaskRepository taskRepository,
            ProjectExecutionEventRepository eventRepository) {
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.eventRepository = eventRepository;
    }

    @Transactional
    public ProjectExecutionEventResponse record(
            UUID projectId,
            UUID taskId,
            String eventType,
            String status,
            String summary,
            String relatedEntityType,
            UUID relatedEntityId) {
        ProjectTask task = taskId == null ? null : taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Execution history task was not found."));
        Project project = task == null
                ? projectRepository.findById(projectId)
                        .orElseThrow(() -> new IllegalArgumentException("Execution history project was not found."))
                : task.getProject();
        if (!project.getId().equals(projectId)) {
            throw new IllegalArgumentException("Execution history task does not belong to the project.");
        }
        String safeSummary = summary == null ? "" : summary.strip();
        if (safeSummary.length() > MAX_SUMMARY_LENGTH) {
            safeSummary = safeSummary.substring(0, MAX_SUMMARY_LENGTH);
        }
        ProjectExecutionEvent event = eventRepository.save(new ProjectExecutionEvent(
                project,
                task,
                requireValue(eventType, 40, "event type"),
                requireValue(status, 30, "status"),
                safeSummary,
                relatedEntityType == null ? null : requireValue(relatedEntityType, 40, "related entity type"),
                relatedEntityId));
        return toResponse(event);
    }

    @Transactional
    public ProjectExecutionEventResponse recordProjectEvent(
            UUID projectId,
            String eventType,
            String status,
            String summary,
            String relatedEntityType,
            UUID relatedEntityId) {
        return record(projectId, null, eventType, status, summary, relatedEntityType, relatedEntityId);
    }

    @Transactional(readOnly = true)
    public List<ProjectExecutionEventResponse> list(UUID accountId, UUID projectId, UUID taskId) {
        Project project = projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found."));
        ProjectTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found."));
        if (!task.getProject().getId().equals(project.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found.");
        }
        return eventRepository.findAllByProject_IdAndTask_IdOrderByCreatedAtDesc(
                        projectId,
                        taskId,
                        PageRequest.of(0, 500))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ProjectExecutionEventResponse> listProject(UUID accountId, UUID projectId) {
        projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found."));
        return eventRepository.findAllByProject_IdAndTaskIsNullOrderByCreatedAtDesc(
                        projectId,
                        PageRequest.of(0, 500))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private ProjectExecutionEventResponse toResponse(ProjectExecutionEvent event) {
        return new ProjectExecutionEventResponse(
                event.getId(),
                event.getEventType(),
                event.getStatus(),
                event.getSummary(),
                event.getRelatedEntityType(),
                event.getRelatedEntityId(),
                event.getCreatedAt());
    }

    private static String requireValue(String value, int maxLength, String field) {
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException("Invalid execution history " + field + ".");
        }
        return value.strip();
    }
}
