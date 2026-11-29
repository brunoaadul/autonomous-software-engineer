package com.ase.application;

import com.ase.api.ProjectCommandExecutionResponse;
import com.ase.api.StartProjectCommandRequest;
import com.ase.domain.CommandExecutionStatus;
import com.ase.domain.Project;
import com.ase.domain.ProjectCommandExecution;
import com.ase.domain.ProjectTask;
import com.ase.domain.TaskStatus;
import com.ase.infrastructure.ProjectCommandExecutionRepository;
import com.ase.infrastructure.ProjectRepository;
import com.ase.infrastructure.ProjectTaskRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.Set;

@Service
public class ProjectCommandService {

    private static final int MAX_OUTPUT_CHARACTERS = 100000;

    private final ProjectRepository projectRepository;
    private final ProjectTaskRepository projectTaskRepository;
    private final ProjectCommandExecutionRepository executionRepository;
    private final ProjectExecutionHistoryService historyService;
    private final ObjectMapper objectMapper;
    private final Path workspaceRoot;
    private final ExecutorService executor;
    private final Map<UUID, Process> runningProcesses = new ConcurrentHashMap<>();
    private final Set<UUID> cancelledExecutions = ConcurrentHashMap.newKeySet();

    public ProjectCommandService(
            ProjectRepository projectRepository,
            ProjectTaskRepository projectTaskRepository,
            ProjectCommandExecutionRepository executionRepository,
            ProjectExecutionHistoryService historyService,
            ObjectMapper objectMapper,
            @Value("${app.workspaces.root:${java.io.tmpdir}/ase-workspaces}") String workspaceRoot) {
        this.projectRepository = projectRepository;
        this.projectTaskRepository = projectTaskRepository;
        this.executionRepository = executionRepository;
        this.historyService = historyService;
        this.objectMapper = objectMapper;
        this.workspaceRoot = Path.of(workspaceRoot).toAbsolutePath().normalize();
        this.executor = Executors.newFixedThreadPool(4);
    }

    @Transactional
    public ProjectCommandExecutionResponse start(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            StartProjectCommandRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectTask task = findOwnedTask(project, taskId);
        if (task.getStatus() != TaskStatus.APPROVED && task.getStatus() != TaskStatus.IN_PROGRESS) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Commands can only run for approved or active tasks.");
        }

        String executable = request.executable().trim().toLowerCase(Locale.ROOT);
        List<String> arguments = request.arguments() == null ? List.of() : request.arguments();
        validateCommand(executable, arguments);

        String argumentsJson;
        try {
            argumentsJson = objectMapper.writeValueAsString(arguments);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Command arguments could not be serialized.", exception);
        }

        ProjectCommandExecution execution = executionRepository.save(
                new ProjectCommandExecution(project, task, executable, argumentsJson, request.timeoutSeconds()));
        historyService.record(
                projectId,
                taskId,
                "COMMAND",
                "RUNNING",
                "Started allowlisted command: " + executable,
                "command_execution",
                execution.getId());
        executor.submit(() -> execute(execution.getId(), projectId, taskId, executable, arguments,
                request.timeoutSeconds()));
        return toResponse(execution);
    }

    @Transactional(readOnly = true)
    public ProjectCommandExecutionResponse get(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            UUID executionId) {
        Project project = findOwnedProject(accountId, projectId);
        findOwnedTask(project, taskId);
        return toResponse(findOwnedExecution(project, taskId, executionId));
    }

    @Transactional(readOnly = true)
    public List<ProjectCommandExecutionResponse> list(
            UUID accountId,
            UUID projectId,
            UUID taskId) {
        Project project = findOwnedProject(accountId, projectId);
        findOwnedTask(project, taskId);
        return executionRepository.findAllByProjectIdAndTaskIdOrderByStartedAtDesc(projectId, taskId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ProjectCommandExecutionResponse cancel(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            UUID executionId) {
        Project project = findOwnedProject(accountId, projectId);
        findOwnedTask(project, taskId);
        ProjectCommandExecution execution = findOwnedExecution(project, taskId, executionId);
        if (execution.getStatus() != CommandExecutionStatus.RUNNING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only running commands can be cancelled.");
        }
        Process process = runningProcesses.get(executionId);
        if (process != null) {
            process.destroyForcibly();
        }
        cancelledExecutions.add(executionId);
        execution.complete(CommandExecutionStatus.CANCELLED, null, execution.getStdout(), "Command cancelled.");
        runningProcesses.remove(executionId);
        historyService.record(
                projectId,
                taskId,
                "COMMAND",
                "CANCELLED",
                "Command execution was cancelled.",
                "command_execution",
                executionId);
        return toResponse(executionRepository.save(execution));
    }

    private void execute(
            UUID executionId,
            UUID projectId,
            UUID taskId,
            String executable,
            List<String> arguments,
            int timeoutSeconds) {
        ProjectCommandExecution execution = executionRepository.findById(executionId).orElse(null);
        if (execution == null) {
            return;
        }
        Path workspace = workspaceRoot.resolve(projectId.toString()).normalize();
        try {
            Files.createDirectories(workspace);
            List<String> command = new ArrayList<>();
            command.add(executable);
            command.addAll(arguments);
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.directory(workspace.toFile());
            sanitizeEnvironment(processBuilder);

            Process process = processBuilder.start();
            runningProcesses.put(executionId, process);
            if (cancelledExecutions.contains(executionId)) {
                process.destroyForcibly();
                return;
            }
            Future<String> stdout = executor.submit(() -> readOutput(process.getInputStream()));
            Future<String> stderr = executor.submit(() -> readOutput(process.getErrorStream()));

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (cancelledExecutions.contains(executionId)) {
                return;
            }
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                execution.complete(
                        CommandExecutionStatus.TIMED_OUT,
                        process.exitValue(),
                        truncate(stdout.get()),
                        truncate(stderr.get()));
            } else {
                String standardOutput = truncate(stdout.get());
                String standardError = truncate(stderr.get());
                int exitCode = process.exitValue();
                execution.complete(
                        exitCode == 0 ? CommandExecutionStatus.SUCCEEDED : CommandExecutionStatus.FAILED,
                        exitCode,
                        standardOutput,
                        standardError);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            execution.complete(CommandExecutionStatus.CANCELLED, null, "", "Command execution was interrupted.");
        } catch (IOException | RuntimeException | ExecutionException exception) {
            execution.complete(
                    CommandExecutionStatus.FAILED,
                    null,
                    "",
                    truncate(exception.getMessage() == null ? exception.getClass().getSimpleName()
                            : exception.getMessage()));
        } finally {
            runningProcesses.remove(executionId);
            if (!cancelledExecutions.contains(executionId)) {
                executionRepository.save(execution);
            }
            historyService.record(
                    projectId,
                    taskId,
                    "COMMAND",
                    execution.getStatus().name(),
                    "Command " + execution.getExecutable() + " finished with status " + execution.getStatus()
                            + ", exit code " + execution.getExitCode() + ".",
                    "command_execution",
                    executionId);
            cancelledExecutions.remove(executionId);
        }
    }

    private void validateCommand(String executable, List<String> arguments) {
        for (String argument : arguments) {
            if (argument == null || argument.isBlank()) {
                throw badRequest("Command arguments cannot contain blank values.");
            }
            if (argument.indexOf('\0') >= 0
                    || argument.matches(".*[;&|<>`].*")
                    || argument.contains("\r")
                    || argument.contains("\n")) {
                throw badRequest("The command argument contains unsafe shell syntax.");
            }
        }

        boolean allowed = switch (executable) {
            case "git" -> arguments.isEmpty()
                    || List.of("status", "rev-parse", "diff", "log").contains(arguments.get(0));
            case "java" -> arguments.isEmpty()
                    || arguments.get(0).equals("-version")
                    || arguments.get(0).equals("-jar")
                    || arguments.get(0).equals("-cp");
            case "mvn", "mvn.cmd" -> arguments.isEmpty()
                    || List.of("test", "compile", "package", "verify", "clean").contains(arguments.get(0));
            case "npm", "npm.cmd" -> arguments.isEmpty()
                    || List.of("test", "run", "install", "ci").contains(arguments.get(0));
            case "gradle", "gradlew", "gradlew.bat" -> arguments.isEmpty()
                    || List.of("test", "build", "clean", "compileJava").contains(arguments.get(0));
            default -> false;
        };
        if (!allowed) {
            throw badRequest("This executable or command is not allowed.");
        }
    }

    private static void sanitizeEnvironment(ProcessBuilder processBuilder) {
        processBuilder.environment().entrySet().removeIf(entry ->
                entry.getKey().toUpperCase(Locale.ROOT).matches(
                        ".*(SECRET|TOKEN|PASSWORD|API_KEY|STRIPE|PRIVATE_KEY).*"));
    }

    private static String readOutput(java.io.InputStream stream) throws IOException {
        return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    }

    private static String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= MAX_OUTPUT_CHARACTERS
                ? value
                : value.substring(0, MAX_OUTPUT_CHARACTERS) + "\n[output truncated]";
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

    private ProjectCommandExecution findOwnedExecution(
            Project project,
            UUID taskId,
            UUID executionId) {
        ProjectCommandExecution execution = executionRepository.findById(executionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Command execution not found."));
        if (!execution.getProject().getId().equals(project.getId())
                || execution.getTask() == null
                || !execution.getTask().getId().equals(taskId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Command execution not found.");
        }
        return execution;
    }

    private ProjectCommandExecutionResponse toResponse(ProjectCommandExecution execution) {
        List<String> arguments;
        try {
            arguments = objectMapper.readValue(
                    execution.getArgumentsJson(),
                    new TypeReference<List<String>>() {
                    });
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored command arguments could not be read.", exception);
        }
        return new ProjectCommandExecutionResponse(
                execution.getId(),
                execution.getTask() == null ? null : execution.getTask().getId(),
                execution.getExecutable(),
                arguments,
                execution.getStatus(),
                execution.getExitCode(),
                execution.getStdout(),
                execution.getStderr(),
                execution.getTimeoutSeconds(),
                execution.getStartedAt(),
                execution.getCompletedAt());
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
