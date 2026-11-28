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
@Table(name = "project_test_repairs")
public class ProjectTestRepair {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    private ProjectTask task;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "failed_test_run_id", nullable = false)
    private ProjectTestRun failedTestRun;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ProjectTestRepairStatus status;

    @Column(name = "failure_signature", nullable = false, length = 64)
    private String failureSignature;

    @Column(name = "fix_signature", length = 64)
    private String fixSignature;

    @Column(columnDefinition = "TEXT")
    private String diagnosis;

    @Column(name = "fix_summary", length = 2000)
    private String fixSummary;

    @Column(name = "changed_files", columnDefinition = "TEXT")
    private String changedFiles;

    @Column(name = "verification_exit_code")
    private Integer verificationExitCode;

    @Column(name = "verification_output", columnDefinition = "TEXT")
    private String verificationOutput;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ProjectTestRepair() {
    }

    public ProjectTestRepair(Project project, ProjectTask task, ProjectTestRun failedTestRun, String failureSignature) {
        this.id = UUID.randomUUID();
        this.project = project;
        this.task = task;
        this.failedTestRun = failedTestRun;
        this.failureSignature = failureSignature;
        this.status = ProjectTestRepairStatus.QUEUED;
        this.createdAt = Instant.now();
    }

    public void markAnalyzing() {
        this.status = ProjectTestRepairStatus.ANALYZING;
    }

    public void markVerifying() {
        this.status = ProjectTestRepairStatus.VERIFYING;
    }

    public void markApplying() {
        this.status = ProjectTestRepairStatus.APPLYING;
    }

    public void recordVerification(
            String diagnosis,
            String fixSummary,
            String changedFiles,
            String fixSignature,
            Integer exitCode,
            String output) {
        this.diagnosis = diagnosis;
        this.fixSummary = fixSummary;
        this.changedFiles = changedFiles;
        this.fixSignature = fixSignature;
        this.verificationExitCode = exitCode;
        this.verificationOutput = output;
    }

    public void complete(
            ProjectTestRepairStatus status,
            String diagnosis,
            String fixSummary,
            String changedFiles,
            String fixSignature,
            Integer verificationExitCode,
            String verificationOutput) {
        this.status = status;
        this.diagnosis = diagnosis;
        this.fixSummary = fixSummary;
        this.changedFiles = changedFiles;
        this.fixSignature = fixSignature;
        this.verificationExitCode = verificationExitCode;
        this.verificationOutput = verificationOutput;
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

    public ProjectTestRun getFailedTestRun() {
        return failedTestRun;
    }

    public ProjectTestRepairStatus getStatus() {
        return status;
    }

    public String getFailureSignature() {
        return failureSignature;
    }

    public String getFixSignature() {
        return fixSignature;
    }

    public String getDiagnosis() {
        return diagnosis;
    }

    public String getFixSummary() {
        return fixSummary;
    }

    public String getChangedFiles() {
        return changedFiles;
    }

    public Integer getVerificationExitCode() {
        return verificationExitCode;
    }

    public String getVerificationOutput() {
        return verificationOutput;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
