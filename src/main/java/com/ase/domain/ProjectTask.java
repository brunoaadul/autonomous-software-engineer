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
@Table(name = "project_tasks")
public class ProjectTask {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(name = "description", nullable = false, length = 10000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskStatus status;

    @Column(name = "interpretation", length = 10000)
    private String interpretation;

    @Column(name = "clarifications", length = 10000)
    private String clarifications;

    @Column(name = "clarification_answers", length = 10000)
    private String clarificationAnswers;

    @Column(name = "acceptance_criteria", length = 10000)
    private String acceptanceCriteria;

    @Column(name = "assumptions", length = 5000)
    private String assumptions;

    @Column(name = "conflicts", length = 5000)
    private String conflicts;

    @Column(name = "implementation_plan", length = 10000)
    private String implementationPlan;

    @Column(name = "review_reason", length = 2000)
    private String reviewReason;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ProjectTask() {
    }

    public ProjectTask(Project project, String description) {
        this.id = UUID.randomUUID();
        this.project = project;
        this.description = description;
        this.status = TaskStatus.SUBMITTED;
        this.createdAt = Instant.now();
    }

    public void setInterpretation(String interpretation) {
        this.interpretation = interpretation;
    }

    public void setClarifications(String clarifications) {
        this.clarifications = clarifications;
    }

    public void setClarificationAnswers(String clarificationAnswers) {
        this.clarificationAnswers = clarificationAnswers;
    }

    public void setAcceptanceCriteria(String acceptanceCriteria) {
        this.acceptanceCriteria = acceptanceCriteria;
    }

    public void setAssumptions(String assumptions) {
        this.assumptions = assumptions;
    }

    public void setConflicts(String conflicts) {
        this.conflicts = conflicts;
    }

    public void setImplementationPlan(String implementationPlan) {
        this.implementationPlan = implementationPlan;
    }

    public void approve() {
        this.status = TaskStatus.APPROVED;
        this.reviewReason = null;
        this.reviewedAt = Instant.now();
    }

    public void reject(String reason) {
        this.status = TaskStatus.REJECTED;
        this.reviewReason = reason;
        this.reviewedAt = Instant.now();
    }

    public boolean canTransitionTo(TaskStatus nextStatus) {
        return switch (status) {
            case APPROVED -> nextStatus == TaskStatus.IN_PROGRESS;
            case IN_PROGRESS -> nextStatus == TaskStatus.BLOCKED || nextStatus == TaskStatus.COMPLETED;
            case BLOCKED -> nextStatus == TaskStatus.IN_PROGRESS;
            default -> false;
        };
    }

    public void transitionTo(TaskStatus nextStatus) {
        if (!canTransitionTo(nextStatus)) {
            throw new IllegalStateException("Invalid task status transition.");
        }
        this.status = nextStatus;
    }

    public UUID getId() {
        return id;
    }

    public String getDescription() {
        return description;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public String getInterpretation() {
        return interpretation;
    }

    public String getClarifications() {
        return clarifications;
    }

    public String getClarificationAnswers() {
        return clarificationAnswers;
    }

    public String getAcceptanceCriteria() {
        return acceptanceCriteria;
    }

    public String getAssumptions() {
        return assumptions;
    }

    public String getConflicts() {
        return conflicts;
    }

    public String getImplementationPlan() {
        return implementationPlan;
    }

    public String getReviewReason() {
        return reviewReason;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public Project getProject() {
        return project;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
