package com.ase.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "project_roadmap_steps", uniqueConstraints = {
        @UniqueConstraint(name = "uk_project_roadmap_steps_task_sequence", columnNames = {"task_id", "sequence_number"})
})
public class ProjectRoadmapStep {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    private ProjectTask task;

    @Column(name = "sequence_number", nullable = false)
    private int sequenceNumber;

    @Column(nullable = false, length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectRoadmapPriority priority;

    @Column(name = "estimated_hours", nullable = false)
    private int estimatedHours;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProjectRoadmapStepStatus status;

    @Column(name = "status_reason", length = 2000)
    private String statusReason;

    @ManyToMany
    @JoinTable(
            name = "project_roadmap_step_dependencies",
            joinColumns = @JoinColumn(name = "step_id"),
            inverseJoinColumns = @JoinColumn(name = "dependency_step_id"))
    @OrderBy("sequenceNumber ASC")
    private Set<ProjectRoadmapStep> dependencies = new LinkedHashSet<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ProjectRoadmapStep() {
    }

    public ProjectRoadmapStep(
            ProjectTask task,
            int sequenceNumber,
            String description,
            ProjectRoadmapPriority priority,
            int estimatedHours) {
        this.id = UUID.randomUUID();
        this.task = task;
        this.sequenceNumber = sequenceNumber;
        this.description = description;
        this.priority = priority;
        this.estimatedHours = estimatedHours;
        this.status = ProjectRoadmapStepStatus.PENDING;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void addDependency(ProjectRoadmapStep dependency) {
        if (dependency == this || !dependency.task.getId().equals(task.getId())
                || dependency.sequenceNumber >= sequenceNumber) {
            throw new IllegalArgumentException("Roadmap dependencies must reference an earlier step in the same task.");
        }
        dependencies.add(dependency);
    }

    public boolean canTransitionTo(ProjectRoadmapStepStatus nextStatus) {
        return switch (status) {
            case PENDING -> nextStatus == ProjectRoadmapStepStatus.IN_PROGRESS
                    || nextStatus == ProjectRoadmapStepStatus.SKIPPED;
            case IN_PROGRESS -> nextStatus == ProjectRoadmapStepStatus.BLOCKED
                    || nextStatus == ProjectRoadmapStepStatus.COMPLETED
                    || nextStatus == ProjectRoadmapStepStatus.FAILED;
            case BLOCKED -> nextStatus == ProjectRoadmapStepStatus.IN_PROGRESS;
            case COMPLETED, SKIPPED -> false;
            case FAILED -> nextStatus == ProjectRoadmapStepStatus.IN_PROGRESS;
        };
    }

    public void transitionTo(ProjectRoadmapStepStatus nextStatus, String reason) {
        if (!canTransitionTo(nextStatus)) {
            throw new IllegalStateException("Invalid roadmap step status transition.");
        }
        this.status = nextStatus;
        this.statusReason = nextStatus == ProjectRoadmapStepStatus.BLOCKED
                || nextStatus == ProjectRoadmapStepStatus.FAILED
                || nextStatus == ProjectRoadmapStepStatus.SKIPPED
                ? reason
                : null;
        if (nextStatus == ProjectRoadmapStepStatus.IN_PROGRESS && startedAt == null) {
            this.startedAt = Instant.now();
        }
        if (nextStatus == ProjectRoadmapStepStatus.IN_PROGRESS) {
            this.completedAt = null;
        } else if (nextStatus == ProjectRoadmapStepStatus.COMPLETED
                || nextStatus == ProjectRoadmapStepStatus.FAILED
                || nextStatus == ProjectRoadmapStepStatus.SKIPPED) {
            this.completedAt = Instant.now();
        }
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public ProjectTask getTask() {
        return task;
    }

    public int getSequenceNumber() {
        return sequenceNumber;
    }

    public String getDescription() {
        return description;
    }

    public ProjectRoadmapPriority getPriority() {
        return priority;
    }

    public int getEstimatedHours() {
        return estimatedHours;
    }

    public ProjectRoadmapStepStatus getStatus() {
        return status;
    }

    public String getStatusReason() {
        return statusReason;
    }

    public Set<ProjectRoadmapStep> getDependencies() {
        return dependencies;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
