package com.ase.application;

import com.ase.api.ProjectTaskResponse;
import com.ase.api.AnswerProjectTaskClarificationsRequest;
import com.ase.api.ProjectTaskStatusEventResponse;
import com.ase.api.ReviewDecision;
import com.ase.api.ReviewProjectTaskRequest;
import com.ase.api.SubmitProjectTaskRequest;
import com.ase.api.TaskStatusAction;
import com.ase.api.UpdateProjectTaskStatusRequest;
import com.ase.domain.Project;
import com.ase.domain.ProjectTask;
import com.ase.domain.ProjectTaskStatusEvent;
import com.ase.domain.TaskStatus;
import com.ase.infrastructure.ProjectRepository;
import com.ase.infrastructure.ProjectTaskRepository;
import com.ase.infrastructure.ProjectTaskStatusEventRepository;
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
    private final ProjectTaskStatusEventRepository statusEventRepository;
    private final TaskInterpreter taskInterpreter;
    private final ProjectMemoryService projectMemoryService;

    public ProjectTaskService(
            ProjectRepository projectRepository,
            ProjectTaskRepository projectTaskRepository,
            ProjectTaskStatusEventRepository statusEventRepository,
            TaskInterpreter taskInterpreter,
            ProjectMemoryService projectMemoryService) {
        this.projectRepository = projectRepository;
        this.projectTaskRepository = projectTaskRepository;
        this.statusEventRepository = statusEventRepository;
        this.taskInterpreter = taskInterpreter;
        this.projectMemoryService = projectMemoryService;
    }

    @Transactional
    public ProjectTaskResponse submit(UUID accountId, UUID projectId, SubmitProjectTaskRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        String description = request.description().trim();
        ProjectTask task = new ProjectTask(project, description);
        TaskAnalysis analysis = taskInterpreter.analyze(
                project,
                description,
                List.of(),
                projectMemoryService.analysisContext(project.getId()));
        task.setInterpretation(analysis.interpretation());
        task.setClarifications(join(analysis.clarificationQuestions()));
        task.setAcceptanceCriteria(join(analysis.acceptanceCriteria()));
        task.setAssumptions(join(analysis.assumptions()));
        task.setConflicts(join(analysis.conflicts()));
        task.setImplementationPlan(join(analysis.implementationPlan()));
        task = projectTaskRepository.save(task);
        statusEventRepository.save(new ProjectTaskStatusEvent(task, null, TaskStatus.SUBMITTED, null));
        return toResponse(task);
    }

    @Transactional(readOnly = true)
    public List<ProjectTaskResponse> list(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        return projectTaskRepository.findAllByProjectIdOrderByCreatedAtDesc(projectId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ProjectTaskResponse answerClarifications(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            AnswerProjectTaskClarificationsRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectTask task = findOwnedTask(project, taskId);
        if (task.getStatus() != TaskStatus.SUBMITTED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Clarifications can only be updated before task review.");
        }

        List<String> questions = split(task.getClarifications());
        if (questions.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This task has no clarification questions.");
        }
        if (request.answers().size() != questions.size()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Provide one answer for each clarification question.");
        }

        List<String> answers = request.answers().stream()
                .map(String::strip)
                .map(answer -> answer.replaceAll("\\s+", " "))
                .toList();
        TaskAnalysis analysis = taskInterpreter.analyze(
                project,
                task.getDescription(),
                answers,
                projectMemoryService.analysisContext(project.getId()));
        task.setClarificationAnswers(join(answers));
        task.setInterpretation(analysis.interpretation());
        task.setAcceptanceCriteria(join(analysis.acceptanceCriteria()));
        task.setAssumptions(join(analysis.assumptions()));
        task.setConflicts(join(analysis.conflicts()));
        task.setImplementationPlan(join(analysis.implementationPlan()));
        return toResponse(projectTaskRepository.save(task));
    }

    @Transactional
    public ProjectTaskResponse review(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            ReviewProjectTaskRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectTask task = findOwnedTask(project, taskId);
        if (task.getStatus() != TaskStatus.SUBMITTED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only submitted tasks can be reviewed.");
        }

        String reason = null;
        if (request.decision() == ReviewDecision.APPROVE) {
            if (!split(task.getClarifications()).isEmpty()
                    && split(task.getClarificationAnswers()).isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Answer the clarification questions before approving this plan.");
            }
            task.approve();
        } else {
            reason = request.reason() == null ? "" : request.reason().trim();
            if (reason.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "A rejection reason is required.");
            }
            task.reject(reason);
        }
        projectTaskRepository.save(task);
        saveStatusEvent(task, TaskStatus.SUBMITTED, task.getStatus(), reason);
        return toResponse(task);
    }

    @Transactional
    public ProjectTaskResponse updateStatus(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            UpdateProjectTaskStatusRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectTask task = findOwnedTask(project, taskId);
        TaskStatus previousStatus = task.getStatus();
        TaskStatus nextStatus = switch (request.action()) {
            case START -> TaskStatus.IN_PROGRESS;
            case BLOCK -> TaskStatus.BLOCKED;
            case RESUME -> TaskStatus.IN_PROGRESS;
            case COMPLETE -> TaskStatus.COMPLETED;
        };
        String reason = request.reason() == null ? null : request.reason().trim();
        if (request.action() == TaskStatusAction.BLOCK && (reason == null || reason.isEmpty())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A reason is required when blocking a task.");
        }
        if (!task.canTransitionTo(nextStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "The requested action is not valid for the current task status.");
        }

        task.transitionTo(nextStatus);
        projectTaskRepository.save(task);
        saveStatusEvent(task, previousStatus, nextStatus, reason);
        return toResponse(task);
    }

    @Transactional(readOnly = true)
    public List<ProjectTaskStatusEventResponse> history(UUID accountId, UUID projectId, UUID taskId) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectTask task = findOwnedTask(project, taskId);
        return statusEventRepository.findAllByTaskIdOrderByCreatedAtAsc(task.getId())
                .stream()
                .map(event -> new ProjectTaskStatusEventResponse(
                        event.getId(),
                        event.getFromStatus(),
                        event.getToStatus(),
                        event.getReason(),
                        event.getCreatedAt()))
                .toList();
    }

    private Project findOwnedProject(UUID accountId, UUID projectId) {
        return projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found."));
    }

    private ProjectTask findOwnedTask(Project project, UUID taskId) {
        ProjectTask task = projectTaskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found."));
        if (!task.getProject().getId().equals(project.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found.");
        }
        return task;
    }

    private void saveStatusEvent(
            ProjectTask task,
            TaskStatus fromStatus,
            TaskStatus toStatus,
            String reason) {
        statusEventRepository.save(new ProjectTaskStatusEvent(task, fromStatus, toStatus, reason));
    }

    private ProjectTaskResponse toResponse(ProjectTask task) {
        List<String> implementationPlan = split(task.getImplementationPlan());
        return new ProjectTaskResponse(
                task.getId(),
                task.getDescription(),
                task.getStatus(),
                task.getInterpretation(),
                split(task.getClarifications()),
                split(task.getClarificationAnswers()),
                split(task.getAcceptanceCriteria()),
                split(task.getAssumptions()),
                split(task.getConflicts()),
                implementationPlan,
                taskInterpreter.implementationTasks(implementationPlan),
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
