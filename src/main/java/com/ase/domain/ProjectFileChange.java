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
@Table(name = "project_file_changes")
public class ProjectFileChange {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(nullable = false, length = 1024)
    private String path;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private FileChangeAction action;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private FileChangeStatus status;

    @Column(name = "previous_content", columnDefinition = "TEXT")
    private String previousContent;

    @Column(name = "proposed_content", columnDefinition = "TEXT")
    private String proposedContent;

    @Column(length = 2000)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected ProjectFileChange() {
    }

    public ProjectFileChange(
            Project project,
            String path,
            FileChangeAction action,
            FileChangeStatus status,
            String previousContent,
            String proposedContent) {
        this.id = UUID.randomUUID();
        this.project = project;
        this.path = path;
        this.action = action;
        this.status = status;
        this.previousContent = previousContent;
        this.proposedContent = proposedContent;
        this.createdAt = Instant.now();
    }

    public void apply() {
        this.status = FileChangeStatus.APPLIED;
        this.resolvedAt = Instant.now();
    }

    public void reject(String reason) {
        this.status = FileChangeStatus.REJECTED;
        this.reason = reason;
        this.resolvedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public Project getProject() {
        return project;
    }

    public String getPath() {
        return path;
    }

    public FileChangeAction getAction() {
        return action;
    }

    public FileChangeStatus getStatus() {
        return status;
    }

    public String getPreviousContent() {
        return previousContent;
    }

    public String getProposedContent() {
        return proposedContent;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }
}
