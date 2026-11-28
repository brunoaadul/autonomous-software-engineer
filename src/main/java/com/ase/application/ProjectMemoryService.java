package com.ase.application;

import com.ase.api.ProjectMemoryEntryRequest;
import com.ase.api.ProjectMemoryEntryResponse;
import com.ase.domain.Project;
import com.ase.domain.ProjectMemoryEntry;
import com.ase.infrastructure.ProjectMemoryEntryRepository;
import com.ase.infrastructure.ProjectRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class ProjectMemoryService {

    private static final int MAX_ANALYSIS_CONTEXT_CHARACTERS = 8000;

    private final ProjectRepository projectRepository;
    private final ProjectMemoryEntryRepository memoryRepository;

    public ProjectMemoryService(
            ProjectRepository projectRepository,
            ProjectMemoryEntryRepository memoryRepository) {
        this.projectRepository = projectRepository;
        this.memoryRepository = memoryRepository;
    }

    @Transactional(readOnly = true)
    public List<ProjectMemoryEntryResponse> list(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        return memoryRepository.findAllByProjectIdOrderByCreatedAtDesc(projectId)
                .stream()
                .map(ProjectMemoryService::toResponse)
                .toList();
    }

    @Transactional
    public ProjectMemoryEntryResponse create(
            UUID accountId,
            UUID projectId,
            ProjectMemoryEntryRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectMemoryEntry entry = new ProjectMemoryEntry(
                project,
                request.title().strip(),
                request.content().strip());
        return toResponse(memoryRepository.save(entry));
    }

    @Transactional
    public ProjectMemoryEntryResponse update(
            UUID accountId,
            UUID projectId,
            UUID entryId,
            ProjectMemoryEntryRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectMemoryEntry entry = findEntry(project, entryId);
        entry.update(request.title().strip(), request.content().strip());
        return toResponse(memoryRepository.save(entry));
    }

    @Transactional
    public void delete(UUID accountId, UUID projectId, UUID entryId) {
        Project project = findOwnedProject(accountId, projectId);
        memoryRepository.delete(findEntry(project, entryId));
    }

    @Transactional(readOnly = true)
    public List<String> analysisContext(UUID projectId) {
        List<String> context = new ArrayList<>();
        int remaining = MAX_ANALYSIS_CONTEXT_CHARACTERS;
        for (ProjectMemoryEntry entry : memoryRepository.findTop20ByProjectIdOrderByCreatedAtDesc(projectId)) {
            String note = entry.getTitle() + ": " + entry.getContent();
            if (note.length() > remaining) {
                if (context.isEmpty()) {
                    context.add(note.substring(0, remaining));
                }
                break;
            }
            context.add(note);
            remaining -= note.length();
            if (remaining == 0) {
                break;
            }
        }
        return List.copyOf(context);
    }

    private Project findOwnedProject(UUID accountId, UUID projectId) {
        return projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found."));
    }

    private ProjectMemoryEntry findEntry(Project project, UUID entryId) {
        ProjectMemoryEntry entry = memoryRepository.findById(entryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Memory entry not found."));
        if (!entry.getProject().getId().equals(project.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Memory entry not found.");
        }
        return entry;
    }

    private static ProjectMemoryEntryResponse toResponse(ProjectMemoryEntry entry) {
        return new ProjectMemoryEntryResponse(
                entry.getId(),
                entry.getTitle(),
                entry.getContent(),
                entry.getCreatedAt());
    }
}
