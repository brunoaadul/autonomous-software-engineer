package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectMemoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/memory")
public class ProjectMemoryController {

    private final ProjectMemoryService projectMemoryService;

    public ProjectMemoryController(ProjectMemoryService projectMemoryService) {
        this.projectMemoryService = projectMemoryService;
    }

    @GetMapping
    public List<ProjectMemoryEntryResponse> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return projectMemoryService.list(principal.accountId(), projectId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectMemoryEntryResponse create(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody ProjectMemoryEntryRequest request) {
        return projectMemoryService.create(principal.accountId(), projectId, request);
    }

    @PutMapping("/{entryId}")
    public ProjectMemoryEntryResponse update(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID entryId,
            @Valid @RequestBody ProjectMemoryEntryRequest request) {
        return projectMemoryService.update(principal.accountId(), projectId, entryId, request);
    }

    @DeleteMapping("/{entryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID entryId) {
        projectMemoryService.delete(principal.accountId(), projectId, entryId);
    }
}
