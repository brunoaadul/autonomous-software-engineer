package com.ase.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "projects")
public class Project {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 5000)
    private String description;

    @Column(nullable = false, length = 2000)
    private String objective;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "repository_url", length = 2048)
    private String repositoryUrl;

    @Column(name = "repository_revision", length = 100)
    private String repositoryRevision;

    @Column(name = "codebase_summary", length = 10000)
    private String codebaseSummary;

    @Column(name = "codebase_inspected_at")
    private Instant codebaseInspectedAt;

    protected Project() {
    }

    public Project(Account account, String name, String description, String objective) {
        this.id = UUID.randomUUID();
        this.account = account;
        this.name = name;
        this.description = description;
        this.objective = objective;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getObjective() {
        return objective;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getRepositoryUrl() {
        return repositoryUrl;
    }

    public String getRepositoryRevision() {
        return repositoryRevision;
    }

    public String getCodebaseSummary() {
        return codebaseSummary;
    }

    public Instant getCodebaseInspectedAt() {
        return codebaseInspectedAt;
    }

    public void setCodebaseInspection(
            String repositoryUrl,
            String repositoryRevision,
            String codebaseSummary,
            Instant codebaseInspectedAt) {
        this.repositoryUrl = repositoryUrl;
        this.repositoryRevision = repositoryRevision;
        this.codebaseSummary = codebaseSummary;
        this.codebaseInspectedAt = codebaseInspectedAt;
    }
}
