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
@Table(name = "project_engineering_runs")
public class ProjectEngineeringRun {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    private ProjectTask task;

    @Column(name = "run_type", nullable = false, length = 30)
    private String runType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ProjectEngineeringRunStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(length = 8000)
    private String summary;

    @Column(name = "verification_output", columnDefinition = "TEXT")
    private String verificationOutput;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ProjectEngineeringRun() {
    }

    public ProjectEngineeringRun(Project project, ProjectTask task, String runType) {
        this.id = UUID.randomUUID();
        this.project = project;
        this.task = task;
        this.runType = runType;
        this.status = ProjectEngineeringRunStatus.QUEUED;
        this.startedAt = Instant.now();
    }

    public void start() {
        this.status = ProjectEngineeringRunStatus.RUNNING;
    }

    public void setAttemptCount(int attemptCount) {
        this.attemptCount = attemptCount;
    }

    public void complete(
            ProjectEngineeringRunStatus status,
            String summary,
            String verificationOutput) {
        this.status = status;
        this.summary = summary;
        this.verificationOutput = verificationOutput;
        this.completedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return project.getId();
    }

    public UUID getTaskId() {
        return task.getId();
    }

    public String getRunType() {
        return runType;
    }

    public ProjectEngineeringRunStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public String getSummary() {
        return summary;
    }

    public String getVerificationOutput() {
        return verificationOutput;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
