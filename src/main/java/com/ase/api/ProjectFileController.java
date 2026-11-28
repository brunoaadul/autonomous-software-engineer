package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectFileService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/codebase")
public class ProjectFileController {

    private final ProjectFileService projectFileService;

    public ProjectFileController(ProjectFileService projectFileService) {
        this.projectFileService = projectFileService;
    }

    @GetMapping("/files")
    public ProjectFileResponse readFile(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @RequestParam String path) {
        return projectFileService.read(principal.accountId(), projectId, path);
    }

    @PutMapping("/files")
    public ResponseEntity<ProjectFileChangeResponse> writeFile(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody ProjectFileChangeRequest request) {
        ProjectFileChangeResponse response =
                projectFileService.write(principal.accountId(), projectId, request);
        HttpStatus status = response.action() == com.ase.domain.FileChangeAction.CREATE
                ? HttpStatus.CREATED
                : HttpStatus.OK;
        return ResponseEntity.status(status).body(response);
    }

    @DeleteMapping("/files")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteFile(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @RequestParam String path) {
        projectFileService.delete(principal.accountId(), projectId, path);
    }

    @PostMapping("/files/proposals")
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectFileChangeResponse proposeFileChange(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody ProjectFileChangeRequest request) {
        return projectFileService.propose(principal.accountId(), projectId, request);
    }

    @PutMapping("/files/proposals/{changeId}/apply")
    public ProjectFileChangeResponse applyFileChange(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID changeId) {
        return projectFileService.applyProposal(principal.accountId(), projectId, changeId);
    }

    @PutMapping("/files/proposals/{changeId}/reject")
    public ProjectFileChangeResponse rejectFileChange(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable UUID changeId,
            @Valid @RequestBody RejectProjectFileChangeRequest request) {
        return projectFileService.rejectProposal(principal.accountId(), projectId, changeId, request);
    }

    @GetMapping("/files/history")
    public List<ProjectFileChangeResponse> history(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return projectFileService.history(principal.accountId(), projectId);
    }
}
