package com.ase.application;

import com.ase.api.GitBranchRequest;
import com.ase.api.GitCommitRequest;
import com.ase.api.GitConflictResolutionRequest;
import com.ase.api.GitPullRequestCreateRequest;
import com.ase.api.GitPullRequestMergeRequest;
import com.ase.api.GitRestoreRequest;
import com.ase.domain.Project;
import com.ase.infrastructure.ProjectRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProjectVersionControlServiceTest {

    @TempDir
    Path temporaryDirectory;

    private final UUID accountId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private ProjectVersionControlService service;
    private Path workspace;

    @BeforeEach
    void setUp() {
        when(projectRepository.findByIdAndAccountId(projectId, accountId))
                .thenReturn(Optional.of(mock(Project.class)));
        workspace = temporaryDirectory.resolve("workspaces").resolve(projectId.toString());
        service = new ProjectVersionControlService(
                projectRepository,
                new ObjectMapper(),
                new GitProcessRunner(),
                temporaryDirectory.resolve("workspaces").toString());
    }

    @Test
    void createsBranchesCommitsSelectedFilesAndRestoresAnEarlierRevision() throws Exception {
        service.initialize(accountId, projectId);
        configureIdentity(workspace);
        Files.writeString(workspace.resolve("README.md"), "Initial instructions.\n");
        git(workspace, "add", "README.md");
        git(workspace, "commit", "-m", "docs: add initial instructions");
        String initialRevision = service.history(accountId, projectId).get(0).hash();

        service.createBranch(accountId, projectId, new GitBranchRequest("feature/version-control"));
        Files.writeString(workspace.resolve("README.md"), "Updated instructions.\n");

        assertEquals(
                "docs(project): update readme",
                service.suggestCommitMessage(accountId, projectId).message());
        service.commit(accountId, projectId,
                new GitCommitRequest(List.of("README.md"), "docs: update project instructions"));

        assertEquals("feature/version-control", service.status(accountId, projectId).branch());
        assertFalse(service.status(accountId, projectId).dirty());
        assertEquals(2, service.history(accountId, projectId).size());

        Files.writeString(workspace.resolve("README.md"), "Uncommitted content.\n");
        service.restore(accountId, projectId,
                new GitRestoreRequest(List.of("README.md"), initialRevision, true));

        assertEquals("Initial instructions.\n", Files.readString(workspace.resolve("README.md")));
        assertTrue(service.status(accountId, projectId).stagedFiles().contains("README.md"));
        service.commit(accountId, projectId,
                new GitCommitRequest(List.of("README.md"), "docs: restore earlier instructions"));
        assertFalse(service.status(accountId, projectId).dirty());
        assertThrows(ResponseStatusException.class,
                () -> service.restore(accountId, projectId,
                        new GitRestoreRequest(List.of("../outside.txt"), "HEAD", true)));
    }

    @Test
    void pullsAndReportsMergeConflictsUntilAnExplicitResolutionIsStaged() throws Exception {
        service.initialize(accountId, projectId);
        configureIdentity(workspace);
        Files.writeString(workspace.resolve("shared.txt"), "start\n");
        git(workspace, "add", "shared.txt");
        git(workspace, "commit", "-m", "chore: add shared file");

        Path remote = temporaryDirectory.resolve("origin.git");
        git(temporaryDirectory, "init", "--bare", "--initial-branch=main", remote.toString());
        git(workspace, "remote", "add", "origin", remote.toString());
        service.push(accountId, projectId);

        Path otherClone = temporaryDirectory.resolve("other-clone");
        git(temporaryDirectory, "clone", remote.toString(), otherClone.toString());
        configureIdentity(otherClone);
        Files.writeString(otherClone.resolve("shared.txt"), "remote version\n");
        git(otherClone, "commit", "-am", "chore: update shared file remotely");
        git(otherClone, "push");

        Files.writeString(workspace.resolve("shared.txt"), "local version\n");
        git(workspace, "commit", "-am", "chore: update shared file locally");
        var pull = service.pull(accountId, projectId);
        assertFalse(pull.succeeded());
        assertEquals(List.of("shared.txt"), pull.conflicts());

        service.resolveConflict(accountId, projectId,
                new GitConflictResolutionRequest("shared.txt", "resolved version\n"));
        assertTrue(service.status(accountId, projectId).conflictedFiles().isEmpty());
        service.commit(accountId, projectId,
                new GitCommitRequest(List.of("shared.txt"), "fix: resolve shared file conflict"));
        service.push(accountId, projectId);

        assertEquals("resolved version\n", Files.readString(workspace.resolve("shared.txt")));
        assertFalse(service.status(accountId, projectId).dirty());
    }

    @Test
    void requiresReviewOfTheCurrentPullRequestDiffBeforeMerging() throws Exception {
        service.initialize(accountId, projectId);
        configureIdentity(workspace);
        Files.writeString(workspace.resolve("source.txt"), "initial\n");
        git(workspace, "add", "source.txt");
        git(workspace, "commit", "-m", "chore: add source file");
        service.createBranch(accountId, projectId, new GitBranchRequest("feature/review-gate"));
        Files.writeString(workspace.resolve("source.txt"), "feature change\n");
        service.commit(accountId, projectId,
                new GitCommitRequest(List.of("source.txt"), "feat: update source file"));

        GitProcessRunner realRunner = new GitProcessRunner();
        GitProcessRunner mockedRunner = spy(realRunner);
        AtomicReference<String> diff = new AtomicReference<>("diff --git a/source.txt b/source.txt\n+feature change\n");
        String details = """
                {"number":12,"title":"Source update","body":"Review this change.","url":"https://github.com/example/repo/pull/12","state":"OPEN","headRefName":"feature/review-gate","headRefOid":"head-sha","baseRefName":"main"}
                """;
        doAnswer(invocation -> {
            Path directory = invocation.getArgument(0);
            List<String> command = invocation.getArgument(1);
            int timeout = invocation.getArgument(2);
            if (command.get(0).equals("gh")) {
                if (command.get(2).equals("create")) {
                    return new GitProcessRunner.Result(
                            0, true, false, "https://github.com/example/repo/pull/12");
                }
                if (command.get(2).equals("list")) {
                    return new GitProcessRunner.Result(0, true, false,
                            "[{\"number\":12,\"title\":\"Source update\",\"url\":\"https://github.com/example/repo/pull/12\",\"state\":\"OPEN\",\"headRefName\":\"feature/review-gate\",\"baseRefName\":\"main\"}]");
                }
                if (command.get(2).equals("view")) {
                    return new GitProcessRunner.Result(0, true, false, details);
                }
                if (command.get(2).equals("diff")) {
                    return new GitProcessRunner.Result(0, true, false, diff.get());
                }
                if (command.get(2).equals("merge")) {
                    return new GitProcessRunner.Result(0, true, false, "Pull request merged.");
                }
            }
            return realRunner.run(directory, command, timeout);
        }).when(mockedRunner).run(any(Path.class), anyList(), anyInt());
        service = new ProjectVersionControlService(
                projectRepository,
                new ObjectMapper(),
                mockedRunner,
                temporaryDirectory.resolve("workspaces").toString());

        service.createPullRequest(accountId, projectId,
                new GitPullRequestCreateRequest("Source update", "Review this change.", "main"));
        assertEquals(1, service.listPullRequests(accountId, projectId, "open").size());
        var review = service.reviewPullRequest(accountId, projectId, 12);
        diff.set("changed after review");
        assertThrows(ResponseStatusException.class,
                () -> service.mergePullRequest(accountId, projectId, 12,
                        new GitPullRequestMergeRequest(review.reviewToken(), "squash")));

        var currentReview = service.reviewPullRequest(accountId, projectId, 12);
        var merged = service.mergePullRequest(accountId, projectId, 12,
                new GitPullRequestMergeRequest(currentReview.reviewToken(), "squash"));
        assertTrue(merged.succeeded());
    }

    private static void configureIdentity(Path repository) throws Exception {
        git(repository, "config", "user.name", "Version Control Test");
        git(repository, "config", "user.email", "version-control@example.test");
        git(repository, "config", "core.autocrlf", "false");
    }

    private static void git(Path workingDirectory, String... arguments) throws Exception {
        java.util.ArrayList<String> command = new java.util.ArrayList<>();
        command.add("git");
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command)
                .directory(workingDirectory.toFile())
                .redirectErrorStream(true)
                .start();
        String output;
        try (var stream = process.getInputStream()) {
            output = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        assertTrue(process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS), "git test command timed out");
        assertEquals(0, process.exitValue(), output);
    }
}
