package com.ase.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "project_command_executions")
public class ProjectCommandExecution {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id")
    private ProjectTask task;

    @Column(nullable = false, length = 64)
    private String executable;

    @Column(name = "arguments_json", nullable = false, length = 10000)
    private String argumentsJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CommandExecutionStatus status;

    @Column(name = "exit_code")
    private Integer exitCode;

    @Column(columnDefinition = "TEXT")
    private String stdout;

    @Column(columnDefinition = "TEXT")
    private String stderr;

    @Column(name = "timeout_seconds", nullable = false)
    private int timeoutSeconds;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ProjectCommandExecution() {
    }

    public ProjectCommandExecution(
            Project project,
            ProjectTask task,
            String executable,
            String argumentsJson,
            int timeoutSeconds) {
        this.id = UUID.randomUUID();
        this.project = project;
        this.task = task;
        this.executable = executable;
        this.argumentsJson = argumentsJson;
        this.status = CommandExecutionStatus.RUNNING;
        this.timeoutSeconds = timeoutSeconds;
        this.startedAt = Instant.now();
    }

    public void complete(CommandExecutionStatus status, Integer exitCode, String stdout, String stderr) {
        this.status = status;
        this.exitCode = exitCode;
        this.stdout = stdout;
        this.stderr = stderr;
        this.completedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public Project getProject() {
        return project;
    }

    public ProjectTask getTask() {
        return task;
    }

    public String getExecutable() {
        return executable;
    }

    public String getArgumentsJson() {
        return argumentsJson;
    }

    public CommandExecutionStatus getStatus() {
        return status;
    }

    public Integer getExitCode() {
        return exitCode;
    }

    public String getStdout() {
        return stdout;
    }

    public String getStderr() {
        return stderr;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
