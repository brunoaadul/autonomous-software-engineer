package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.ProjectVersionControlService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/version-control")
public class ProjectVersionControlController {

    private final ProjectVersionControlService versionControlService;

    public ProjectVersionControlController(ProjectVersionControlService versionControlService) {
        this.versionControlService = versionControlService;
    }

    @GetMapping("/status")
    public GitStatusResponse status(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return versionControlService.status(principal.accountId(), projectId);
    }

    @GetMapping("/branches")
    public List<String> branches(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return versionControlService.status(principal.accountId(), projectId).localBranches();
    }

    @PostMapping("/initialize")
    @ResponseStatus(HttpStatus.CREATED)
    public GitOperationResponse initialize(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return versionControlService.initialize(principal.accountId(), projectId);
    }

    @PostMapping("/branches")
    public GitOperationResponse createBranch(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody GitBranchRequest request) {
        return versionControlService.createBranch(principal.accountId(), projectId, request);
    }

    @GetMapping("/commit-message")
    public GitCommitMessageResponse suggestCommitMessage(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return versionControlService.suggestCommitMessage(principal.accountId(), projectId);
    }

    @GetMapping("/history")
    public List<GitCommitSummary> history(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return versionControlService.history(principal.accountId(), projectId);
    }

    @PostMapping("/commits")
    public GitOperationResponse commit(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody GitCommitRequest request) {
        return versionControlService.commit(principal.accountId(), projectId, request);
    }

    @PostMapping("/push")
    public GitOperationResponse push(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return versionControlService.push(principal.accountId(), projectId);
    }

    @PostMapping("/pull")
    public GitOperationResponse pull(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return versionControlService.pull(principal.accountId(), projectId);
    }

    @GetMapping("/diff")
    public GitDiffResponse diff(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @RequestParam(defaultValue = "false") boolean staged) {
        return versionControlService.diff(principal.accountId(), projectId, staged);
    }

    @PostMapping("/restore")
    public GitOperationResponse restore(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody GitRestoreRequest request) {
        return versionControlService.restore(principal.accountId(), projectId, request);
    }

    @GetMapping("/conflicts")
    public List<String> conflicts(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return versionControlService.status(principal.accountId(), projectId).conflictedFiles();
    }

    @PostMapping("/conflicts/resolve")
    public GitOperationResponse resolveConflict(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody GitConflictResolutionRequest request) {
        return versionControlService.resolveConflict(principal.accountId(), projectId, request);
    }

    @GetMapping("/pull-requests")
    public List<GitPullRequestSummary> pullRequests(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @RequestParam(defaultValue = "open") String state) {
        return versionControlService.listPullRequests(principal.accountId(), projectId, state);
    }

    @PostMapping("/pull-requests")
    public GitOperationResponse createPullRequest(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody GitPullRequestCreateRequest request) {
        return versionControlService.createPullRequest(principal.accountId(), projectId, request);
    }

    @GetMapping("/pull-requests/{number}/review")
    public GitPullRequestReviewResponse reviewPullRequest(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable int number) {
        return versionControlService.reviewPullRequest(principal.accountId(), projectId, number);
    }

    @PostMapping("/pull-requests/{number}/merge")
    public GitOperationResponse mergePullRequest(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @PathVariable int number,
            @Valid @RequestBody GitPullRequestMergeRequest request) {
        return versionControlService.mergePullRequest(
                principal.accountId(), projectId, number, request);
    }
}
