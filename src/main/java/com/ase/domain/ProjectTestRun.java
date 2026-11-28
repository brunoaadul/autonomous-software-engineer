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
@Table(name = "project_test_runs")
public class ProjectTestRun {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    private ProjectTask task;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectTestFramework framework;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectTestRunStatus status;

    @Column(name = "exit_code")
    private Integer exitCode;

    @Column(name = "test_count")
    private Integer testCount;

    @Column(name = "failure_count")
    private Integer failureCount;

    @Column(name = "error_count")
    private Integer errorCount;

    @Column(name = "skipped_count")
    private Integer skippedCount;

    @Column(columnDefinition = "TEXT")
    private String output;

    @Column(nullable = false, length = 1024)
    private String workingDirectory;

    @Column(name = "timeout_seconds", nullable = false)
    private int timeoutSeconds;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ProjectTestRun() {
    }

    public ProjectTestRun(
            Project project,
            ProjectTask task,
            ProjectTestFramework framework,
            String workingDirectory,
            int timeoutSeconds) {
        this.id = UUID.randomUUID();
        this.project = project;
        this.task = task;
        this.framework = framework;
        this.workingDirectory = workingDirectory;
        this.timeoutSeconds = timeoutSeconds;
        this.status = ProjectTestRunStatus.QUEUED;
        this.startedAt = Instant.now();
    }

    public void start() {
        this.status = ProjectTestRunStatus.RUNNING;
    }

    public void complete(
            ProjectTestRunStatus status,
            Integer exitCode,
            Integer testCount,
            Integer failureCount,
            Integer errorCount,
            Integer skippedCount,
            String output) {
        this.status = status;
        this.exitCode = exitCode;
        this.testCount = testCount;
        this.failureCount = failureCount;
        this.errorCount = errorCount;
        this.skippedCount = skippedCount;
        this.output = output;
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

    public ProjectTestFramework getFramework() {
        return framework;
    }

    public ProjectTestRunStatus getStatus() {
        return status;
    }

    public Integer getExitCode() {
        return exitCode;
    }

    public Integer getTestCount() {
        return testCount;
    }

    public Integer getFailureCount() {
        return failureCount;
    }

    public Integer getErrorCount() {
        return errorCount;
    }

    public Integer getSkippedCount() {
        return skippedCount;
    }

    public String getOutput() {
        return output;
    }

    public String getWorkingDirectory() {
        return workingDirectory;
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
