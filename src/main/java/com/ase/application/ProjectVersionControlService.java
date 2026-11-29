package com.ase.application;

import com.ase.api.GitBranchRequest;
import com.ase.api.GitCommitSummary;
import com.ase.api.GitCommitMessageResponse;
import com.ase.api.GitCommitRequest;
import com.ase.api.GitConflictResolutionRequest;
import com.ase.api.GitDiffResponse;
import com.ase.api.GitOperationResponse;
import com.ase.api.GitPullRequestCreateRequest;
import com.ase.api.GitPullRequestMergeRequest;
import com.ase.api.GitPullRequestReviewResponse;
import com.ase.api.GitPullRequestSummary;
import com.ase.api.GitRestoreRequest;
import com.ase.api.GitStatusResponse;
import com.ase.domain.Project;
import com.ase.infrastructure.ProjectRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ProjectVersionControlService {

    private static final int COMMAND_TIMEOUT_SECONDS = 30;
    private static final long REVIEW_TOKEN_LIFETIME_SECONDS = 300;

    private final ProjectRepository projectRepository;
    private final ObjectMapper objectMapper;
    private final Path workspaceRoot;
    private final GitProcessRunner processRunner;
    private final Map<String, ReviewGrant> reviewGrants = new ConcurrentHashMap<>();

    public ProjectVersionControlService(
            ProjectRepository projectRepository,
            ObjectMapper objectMapper,
            GitProcessRunner processRunner,
            @Value("${app.workspaces.root:${java.io.tmpdir}/ase-workspaces}") String workspaceRoot) {
        this.projectRepository = projectRepository;
        this.objectMapper = objectMapper;
        this.processRunner = processRunner;
        this.workspaceRoot = Path.of(workspaceRoot).toAbsolutePath().normalize();
    }

    public GitStatusResponse status(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        Path root = projectRoot(projectId, false);
        if (root == null || !isRepository(root)) {
            return emptyStatus();
        }
        return readStatus(root);
    }

    public GitOperationResponse initialize(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        Path root = projectRoot(projectId, true);
        if (isRepository(root)) {
            throw conflict("The project already has a Git repository.");
        }
        if (Files.exists(root.resolve(".git"))) {
            throw conflict("The project workspace contains invalid Git metadata and was not changed.");
        }
        requireSuccess(root, List.of("git", "init", "--initial-branch=main"), "Repository initialization");
        return operation("initialize", "Initialized a Git repository on branch main.", root);
    }

    public GitOperationResponse createBranch(UUID accountId, UUID projectId, GitBranchRequest request) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        validateBranchName(root, request.name());
        requireSuccess(root, List.of("git", "switch", "-c", request.name()), "Branch creation");
        return operation("create-branch", "Created and switched to branch " + request.name() + ".", root);
    }

    public GitCommitMessageResponse suggestCommitMessage(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        GitStatusResponse status = readStatus(requireProjectRepository(projectId));
        List<String> changed = changedFiles(status);
        if (changed.isEmpty()) {
            throw conflict("There are no project changes to describe.");
        }

        List<String> ordered = changed.stream().distinct().sorted().toList();
        String scope = scopeFor(ordered);
        String prefix = ordered.stream().allMatch(ProjectVersionControlService::isDocumentationPath)
                ? "docs"
                : ordered.stream().allMatch(ProjectVersionControlService::isTestPath)
                        ? "test"
                        : ordered.stream().anyMatch(ProjectVersionControlService::isBuildPath)
                                ? "build"
                                : "chore";
        String description = ordered.size() == 1
                ? "update " + fileLabel(ordered.get(0))
                : "update " + ordered.size() + " project files";
        return new GitCommitMessageResponse(prefix + "(" + scope + "): " + description);
    }

    public List<GitCommitSummary> history(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        GitProcessRunner.Result result = execute(root, List.of(
                "git", "log", "-20", "--format=%H%x1f%an%x1f%aI%x1f%s"));
        requireCommandSuccess(result, "Commit history");
        List<GitCommitSummary> commits = new ArrayList<>();
        for (String line : result.output().lines().toList()) {
            String[] fields = line.split("\u001f", 4);
            if (fields.length == 4) {
                try {
                    commits.add(new GitCommitSummary(
                            fields[0],
                            fields[1],
                            Instant.parse(fields[2]),
                            fields[3]));
                } catch (RuntimeException exception) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_GATEWAY,
                            "Git returned invalid commit history.");
                }
            }
        }
        return List.copyOf(commits);
    }

    public GitOperationResponse commit(UUID accountId, UUID projectId, GitCommitRequest request) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        if (request.message() == null || request.message().isBlank() || request.message().contains("\0")) {
            throw badRequest("A valid commit message is required.");
        }
        List<String> paths = validateTrackedOrPresentPaths(root, request.paths());
        List<String> addCommand = new ArrayList<>(List.of("git", "add", "--"));
        paths.stream().map(ProjectVersionControlService::literalPathspec).forEach(addCommand::add);
        requireSuccess(root, addCommand, "Staging project changes");
        requireSuccess(root, List.of("git", "commit", "-m", request.message().trim()), "Commit");
        return operation("commit", "Committed the selected project files.", root);
    }

    public GitOperationResponse push(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        GitStatusResponse current = readStatus(root);
        if (current.branch() == null || current.branch().isBlank()
                || current.branch().equals("(detached HEAD)")) {
            throw conflict("Push requires a checked-out branch.");
        }
        if (!current.remotes().contains("origin")) {
            throw conflict("Push requires an origin remote.");
        }
        GitProcessRunner.Result result = execute(root, List.of("git", "push", "-u", "origin", "HEAD"));
        requireCommandSuccess(result, "Push");
        return new GitOperationResponse(
                "push", true, messageOrDefault(result.output(), "Changes were pushed to origin."),
                List.of(), readStatus(root));
    }

    public GitOperationResponse pull(UUID accountId, UUID projectId) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        GitStatusResponse current = readStatus(root);
        if (current.dirty()) {
            throw conflict("Commit or restore local changes before pulling.");
        }
        if (!current.remotes().contains("origin")) {
            throw conflict("Pull requires an origin remote.");
        }
        GitProcessRunner.Result upstream = execute(
                root,
                List.of("git", "rev-parse", "--abbrev-ref", "--symbolic-full-name", "@{upstream}"));
        if (upstream.exitCode() != 0) {
            throw conflict("The current branch has no upstream. Push it with upstream tracking before pulling.");
        }

        GitProcessRunner.Result result = execute(root, List.of("git", "pull", "--no-edit", "--no-rebase"));
        GitStatusResponse afterPull = readStatus(root);
        if (!result.completed()) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Pull timed out.");
        }
        if (result.exitCode() != 0 && !afterPull.conflictedFiles().isEmpty()) {
            return new GitOperationResponse(
                    "pull", false,
                    "Pull stopped on merge conflicts. Resolve each listed file before continuing.",
                    afterPull.conflictedFiles(),
                    afterPull);
        }
        requireCommandSuccess(result, "Pull");
        return new GitOperationResponse(
                "pull", true, messageOrDefault(result.output(), "Changes were pulled from origin."),
                List.of(), afterPull);
    }

    public GitDiffResponse diff(UUID accountId, UUID projectId, boolean staged) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        List<String> command = staged
                ? List.of("git", "diff", "--cached", "--no-ext-diff", "--no-color", "--")
                : List.of("git", "diff", "--no-ext-diff", "--no-color", "--");
        GitProcessRunner.Result result = execute(root, command);
        requireCommandSuccess(result, "Diff");
        return new GitDiffResponse(staged, result.output(), result.truncated());
    }

    public GitOperationResponse restore(UUID accountId, UUID projectId, GitRestoreRequest request) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        if (!request.confirmDiscard()) {
            throw badRequest("Confirm discarding selected changes before restoring files.");
        }
        List<String> paths = validateTrackedPaths(root, request.paths());
        String sourceRevision = request.sourceRevision() == null || request.sourceRevision().isBlank()
                ? "HEAD"
                : request.sourceRevision().trim();
        validateRevision(root, sourceRevision);
        List<String> command = new ArrayList<>(List.of(
                "git", "restore", "--source=" + sourceRevision, "--staged", "--worktree", "--"));
        paths.stream().map(ProjectVersionControlService::literalPathspec).forEach(command::add);
        requireSuccess(root, command, "Restore");
        return operation("restore", "Restored the selected files from " + sourceRevision + ".", root);
    }

    public GitOperationResponse resolveConflict(
            UUID accountId,
            UUID projectId,
            GitConflictResolutionRequest request) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        String path = normalizeProjectPath(root, request.path(), false);
        if (request.content() == null) {
            throw badRequest("Resolved file content is required.");
        }
        if (!readStatus(root).conflictedFiles().contains(path)) {
            throw conflict("The selected file is not currently conflicted.");
        }
        Path target = resolveSafePath(root, path);
        try {
            Files.createDirectories(target.getParent());
            Files.writeString(target, request.content(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The conflict resolution could not be written.");
        }
        requireSuccess(root, List.of("git", "add", "--", literalPathspec(path)), "Conflict resolution");
        return operation("resolve-conflict", "Saved and staged the selected conflict resolution.", root);
    }

    public GitOperationResponse createPullRequest(
            UUID accountId,
            UUID projectId,
            GitPullRequestCreateRequest request) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        if (request.title() == null || request.title().isBlank()
                || request.title().contains("\0")
                || (request.body() != null && request.body().contains("\0"))) {
            throw badRequest("A valid pull-request title and description are required.");
        }
        GitStatusResponse current = readStatus(root);
        if (current.dirty()) {
            throw conflict("Commit or restore local changes before creating a pull request.");
        }
        if (current.branch() == null || current.branch().isBlank() || current.branch().equals("main")) {
            throw conflict("Create and push a development branch before opening a pull request.");
        }
        validateBranchName(root, request.baseBranch());
        GitProcessRunner.Result result = execute(root, List.of(
                "gh", "pr", "create",
                "--head", current.branch(),
                "--base", request.baseBranch(),
                "--title", request.title().trim(),
                "--body", request.body() == null ? "" : request.body()));
        requireCommandSuccess(result, "Pull-request creation");
        return new GitOperationResponse(
                "create-pull-request", true,
                messageOrDefault(result.output(), "Pull request created."),
                List.of(), readStatus(root));
    }

    public List<GitPullRequestSummary> listPullRequests(UUID accountId, UUID projectId, String state) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        if (!List.of("open", "closed", "merged", "all").contains(state)) {
            throw badRequest("Pull-request state must be open, closed, merged, or all.");
        }
        GitProcessRunner.Result result = execute(root, List.of(
                "gh", "pr", "list", "--state", state, "--json",
                "number,title,url,state,headRefName,baseRefName"));
        requireCommandSuccess(result, "Pull-request listing");
        try {
            JsonNode entries = objectMapper.readTree(result.output());
            List<GitPullRequestSummary> pullRequests = new ArrayList<>();
            for (JsonNode entry : entries) {
                pullRequests.add(new GitPullRequestSummary(
                        entry.path("number").asInt(),
                        entry.path("title").asText(),
                        entry.path("url").asText(),
                        entry.path("state").asText(),
                        entry.path("headRefName").asText(),
                        entry.path("baseRefName").asText()));
            }
            return List.copyOf(pullRequests);
        } catch (JsonProcessingException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "GitHub CLI returned an invalid pull-request response.");
        }
    }

    public GitPullRequestReviewResponse reviewPullRequest(
            UUID accountId,
            UUID projectId,
            int number) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        JsonNode details = pullRequestDetails(root, number);
        if (!"OPEN".equalsIgnoreCase(details.path("state").asText())) {
            throw conflict("Only open pull requests can be reviewed for merging.");
        }
        GitProcessRunner.Result diff = execute(root, List.of("gh", "pr", "diff", Integer.toString(number)));
        requireCommandSuccess(diff, "Pull-request diff");
        if (diff.truncated()) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "The pull-request diff is too large to safely review in the workbench.");
        }

        String token = UUID.randomUUID().toString();
        reviewGrants.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(Instant.now()));
        reviewGrants.put(token, new ReviewGrant(
                accountId,
                projectId,
                number,
                details.path("headRefOid").asText(),
                sha256(diff.output()),
                Instant.now().plusSeconds(REVIEW_TOKEN_LIFETIME_SECONDS)));
        return new GitPullRequestReviewResponse(
                number,
                details.path("title").asText(),
                details.path("body").asText(),
                details.path("url").asText(),
                details.path("state").asText(),
                details.path("headRefName").asText(),
                details.path("headRefOid").asText(),
                details.path("baseRefName").asText(),
                diff.output(),
                token);
    }

    public GitOperationResponse mergePullRequest(
            UUID accountId,
            UUID projectId,
            int number,
            GitPullRequestMergeRequest request) {
        findOwnedProject(accountId, projectId);
        Path root = requireProjectRepository(projectId);
        if (request.reviewToken() == null || request.method() == null) {
            throw badRequest("Review the current pull-request diff and select a merge method.");
        }
        ReviewGrant grant = reviewGrants.get(request.reviewToken());
        if (grant == null || !grant.accountId().equals(accountId)
                || !grant.projectId().equals(projectId) || grant.number() != number
                || grant.expiresAt().isBefore(Instant.now())) {
            reviewGrants.remove(request.reviewToken());
            throw conflict("Review this pull request's current diff before merging.");
        }

        JsonNode details = pullRequestDetails(root, number);
        if (!"OPEN".equalsIgnoreCase(details.path("state").asText())) {
            throw conflict("Only open pull requests can be merged.");
        }
        GitProcessRunner.Result diff = execute(root, List.of("gh", "pr", "diff", Integer.toString(number)));
        requireCommandSuccess(diff, "Pull-request diff");
        if (!grant.headSha().equals(details.path("headRefOid").asText())
                || !grant.diffHash().equals(sha256(diff.output()))) {
            reviewGrants.remove(request.reviewToken());
            throw conflict("The pull request changed after review. Review the current diff before merging.");
        }
        String method = switch (request.method()) {
            case "merge" -> "--merge";
            case "squash" -> "--squash";
            case "rebase" -> "--rebase";
            default -> throw badRequest("The merge method is invalid.");
        };
        GitProcessRunner.Result result = execute(
                root, List.of("gh", "pr", "merge", Integer.toString(number), method));
        requireCommandSuccess(result, "Pull-request merge");
        reviewGrants.remove(request.reviewToken());
        return new GitOperationResponse(
                "merge-pull-request", true,
                messageOrDefault(result.output(), "Pull request merged."),
                List.of(), readStatus(root));
    }

    private JsonNode pullRequestDetails(Path root, int number) {
        if (number < 1) {
            throw badRequest("Pull-request number must be positive.");
        }
        GitProcessRunner.Result result = execute(root, List.of(
                "gh", "pr", "view", Integer.toString(number), "--json",
                "number,title,body,url,state,headRefName,headRefOid,baseRefName"));
        requireCommandSuccess(result, "Pull-request details");
        try {
            return objectMapper.readTree(result.output());
        } catch (JsonProcessingException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "GitHub CLI returned invalid pull-request details.");
        }
    }

    private GitStatusResponse readStatus(Path root) {
        GitProcessRunner.Result status = execute(root, List.of(
                "git", "status", "--porcelain=v1", "-z", "--untracked-files=all", "--no-renames"));
        requireCommandSuccess(status, "Repository status");
        GitProcessRunner.Result currentBranch = execute(root, List.of("git", "symbolic-ref", "--short", "-q", "HEAD"));
        String branch = currentBranch.exitCode() == 0 ? currentBranch.output().trim() : "(detached HEAD)";

        List<String> staged = new ArrayList<>();
        List<String> modified = new ArrayList<>();
        List<String> untracked = new ArrayList<>();
        List<String> conflicts = new ArrayList<>();
        for (String entry : status.output().split("\0")) {
            if (entry.length() < 4) {
                continue;
            }
            String code = entry.substring(0, 2);
            String path = entry.substring(3);
            if (code.equals("??")) {
                untracked.add(path);
            } else {
                if (!code.startsWith(" ")) {
                    staged.add(path);
                }
                if (code.length() > 1 && code.charAt(1) != ' ') {
                    modified.add(path);
                }
                if (code.contains("U") || code.equals("AA") || code.equals("DD")) {
                    conflicts.add(path);
                }
            }
        }
        List<String> branches = localBranches(root, branch);
        List<String> remotes = lines(execute(root, List.of("git", "remote")));
        boolean merging = Files.isRegularFile(root.resolve(".git").resolve("MERGE_HEAD"));
        boolean dirty = !staged.isEmpty() || !modified.isEmpty() || !untracked.isEmpty();
        return new GitStatusResponse(
                true,
                branch,
                dirty,
                merging,
                0,
                0,
                List.copyOf(staged),
                List.copyOf(modified),
                List.copyOf(untracked),
                List.copyOf(conflicts),
                branches,
                remotes);
    }

    private static List<String> localBranches(Path root, String currentBranch) {
        Set<String> branches = new java.util.TreeSet<>();
        Path branchDirectory = root.resolve(".git").resolve("refs").resolve("heads");
        if (Files.isDirectory(branchDirectory)) {
            try (var paths = Files.walk(branchDirectory)) {
                paths.filter(Files::isRegularFile)
                        .map(branchDirectory::relativize)
                        .map(path -> path.toString().replace('\\', '/'))
                        .filter(name -> !name.isBlank())
                        .forEach(branches::add);
            } catch (IOException exception) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Local Git branches could not be read.");
            }
        }
        Path packedReferences = root.resolve(".git").resolve("packed-refs");
        if (Files.isRegularFile(packedReferences)) {
            try {
                for (String line : Files.readAllLines(packedReferences, StandardCharsets.UTF_8)) {
                    if (line.startsWith("#") || line.startsWith("^")) {
                        continue;
                    }
                    int separator = line.indexOf(' ');
                    if (separator >= 0 && line.startsWith("refs/heads/")) {
                        branches.add(line.substring("refs/heads/".length(), separator));
                    }
                }
            } catch (IOException exception) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Packed Git branches could not be read.");
            }
        }
        if (!currentBranch.isBlank() && !currentBranch.equals("(detached HEAD)")) {
            branches.add(currentBranch);
        }
        return List.copyOf(branches);
    }

    private List<String> validateTrackedOrPresentPaths(Path root, List<String> requested) {
        List<String> paths = validatePaths(root, requested);
        for (String path : paths) {
            Path file = resolveSafePath(root, path);
            if (Files.exists(file) && !Files.isRegularFile(file)) {
                throw badRequest("Only individual files can be committed.");
            }
            if (!Files.exists(file)) {
                GitProcessRunner.Result tracked = execute(root, List.of(
                        "git", "ls-files", "--error-unmatch", "--", literalPathspec(path)));
                if (tracked.exitCode() != 0) {
                    throw badRequest("A selected file does not exist in the project repository.");
                }
            }
        }
        return paths;
    }

    private List<String> validateTrackedPaths(Path root, List<String> requested) {
        List<String> paths = validatePaths(root, requested);
        for (String path : paths) {
            GitProcessRunner.Result tracked = execute(root, List.of(
                    "git", "ls-files", "--error-unmatch", "--", literalPathspec(path)));
            requireCommandSuccess(tracked, "File restore");
        }
        return paths;
    }

    private List<String> validatePaths(Path root, List<String> requested) {
        if (requested == null || requested.isEmpty() || requested.size() > 100) {
            throw badRequest("Select between one and 100 project files.");
        }
        List<String> paths = new ArrayList<>();
        HashSet<String> unique = new HashSet<>();
        for (String path : requested) {
            String normalized = normalizeProjectPath(root, path, true);
            if (!unique.add(normalized)) {
                throw badRequest("A project file cannot be selected more than once.");
            }
            paths.add(normalized);
        }
        return List.copyOf(paths);
    }

    private String normalizeProjectPath(Path root, String value, boolean allowMissing) {
        if (value == null || value.isBlank()) {
            throw badRequest("A project file path is required.");
        }
        String normalized = value.trim().replace('\\', '/');
        if (normalized.chars().anyMatch(Character::isISOControl)) {
            throw badRequest("The project file path is invalid.");
        }
        Path relative;
        try {
            relative = Path.of(normalized);
        } catch (RuntimeException exception) {
            throw badRequest("The project file path is invalid.");
        }
        if (relative.isAbsolute() || normalized.contains(":") || normalized.contains("\0")) {
            throw badRequest("The project file path must stay within the project repository.");
        }
        for (Path segment : relative) {
            if (segment.toString().isBlank() || segment.toString().equals(".")
                    || segment.toString().equals("..") || segment.toString().equalsIgnoreCase(".git")) {
                throw badRequest("The project file path is invalid.");
            }
        }
        if (TestSandboxWorkspace.isSensitiveFile(relative.getFileName().toString())) {
            throw badRequest("Sensitive credential files cannot be staged, restored, or resolved.");
        }
        Path target = root.resolve(relative).normalize();
        if (!target.startsWith(root)) {
            throw badRequest("The project file path must stay within the project repository.");
        }
        if (!allowMissing && !Files.exists(target)) {
            throw badRequest("The selected conflict file does not exist.");
        }
        Path current = root;
        for (Path segment : root.relativize(target)) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw badRequest("Symbolic links cannot be staged or modified by Git operations.");
            }
        }
        return relative.normalize().toString().replace('\\', '/');
    }

    private Path resolveSafePath(Path root, String relative) {
        String normalized = normalizeProjectPath(root, relative, true);
        Path target = root.resolve(normalized).normalize();
        if (!target.startsWith(root)) {
            throw badRequest("The project file path must stay within the project repository.");
        }
        return target;
    }

    private void validateBranchName(Path root, String name) {
        if (name == null || name.isBlank() || name.length() > 200) {
            throw badRequest("A branch name between one and 200 characters is required.");
        }
        GitProcessRunner.Result result = execute(root, List.of("git", "check-ref-format", "--branch", name));
        requireCommandSuccess(result, "Branch name validation");
    }

    private void validateRevision(Path root, String revision) {
        if (revision.length() > 200 || !revision.matches("[A-Za-z0-9._/-]+")
                || revision.startsWith("-") || revision.contains("..")) {
            throw badRequest("The restore revision is invalid.");
        }
        GitProcessRunner.Result result = execute(
                root, List.of("git", "cat-file", "-e", revision + "^{commit}"));
        if (result.exitCode() != 0) {
            throw badRequest("The selected restore revision does not exist in this repository.");
        }
    }

    private GitOperationResponse operation(String name, String message, Path root) {
        return new GitOperationResponse(name, true, message, List.of(), readStatus(root));
    }

    private GitStatusResponse emptyStatus() {
        return new GitStatusResponse(false, null, false, false, 0, 0,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private Path projectRoot(UUID projectId, boolean create) {
        Path root = workspaceRoot.resolve(projectId.toString()).normalize();
        if (!root.startsWith(workspaceRoot)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The project workspace path is invalid.");
        }
        try {
            if (create) {
                Files.createDirectories(workspaceRoot);
                Files.createDirectories(root);
            }
            if (!Files.exists(root)) {
                return null;
            }
            if (!Files.isDirectory(root) || Files.isSymbolicLink(root)
                    || !root.toRealPath().startsWith(workspaceRoot.toRealPath())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "The project workspace is outside its configured root.");
            }
            return root;
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The project workspace is unavailable.");
        }
    }

    private boolean isRepository(Path root) {
        GitProcessRunner.Result result = execute(root, List.of("git", "rev-parse", "--is-inside-work-tree"));
        return result.completed() && result.exitCode() == 0 && result.output().trim().equals("true");
    }

    private void requireRepository(Path root) {
        if (!isRepository(root)) {
            throw conflict("Initialize Git or import a Git repository before using version control.");
        }
    }

    private Path requireProjectRepository(UUID projectId) {
        Path root = projectRoot(projectId, false);
        if (root == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The project workspace does not exist.");
        }
        requireRepository(root);
        return root;
    }

    private Project findOwnedProject(UUID accountId, UUID projectId) {
        return projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found."));
    }

    private GitProcessRunner.Result execute(Path root, List<String> command) {
        try {
            return processRunner.run(root, command, COMMAND_TIMEOUT_SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Git operation was interrupted.");
        } catch (IOException exception) {
            if (command.get(0).equals("gh")) {
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "GitHub CLI is not installed or could not be started.");
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Git is not installed or unavailable.");
        }
    }

    private void requireSuccess(Path root, List<String> command, String operation) {
        requireCommandSuccess(execute(root, command), operation);
    }

    private static void requireCommandSuccess(GitProcessRunner.Result result, String operation) {
        if (!result.completed()) {
            String details = result.output().isBlank() ? "" : " " + truncate(result.output(), 1000);
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, operation + " timed out." + details);
        }
        if (result.exitCode() != 0) {
            String details = result.output().isBlank() ? "" : " " + truncate(result.output(), 1000);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, operation + " failed." + details);
        }
    }

    private static List<String> lines(GitProcessRunner.Result result) {
        requireCommandSuccess(result, "Git metadata lookup");
        return result.output().lines().map(String::trim).filter(line -> !line.isEmpty()).toList();
    }

    private static List<String> changedFiles(GitStatusResponse status) {
        List<String> paths = new ArrayList<>();
        paths.addAll(status.stagedFiles());
        paths.addAll(status.modifiedFiles());
        paths.addAll(status.untrackedFiles());
        return paths.stream().distinct().toList();
    }

    private static String scopeFor(List<String> paths) {
        String first = paths.get(0);
        String[] segments = first.split("/");
        if (segments.length > 1) {
            return normalizeScope(segments.length > 2 ? segments[1] : segments[0]);
        }
        return "project";
    }

    private static String normalizeScope(String scope) {
        String normalized = scope.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]+", "-");
        return normalized.isBlank() ? "project" : normalized.substring(0, Math.min(40, normalized.length()));
    }

    private static boolean isDocumentationPath(String path) {
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        return lower.startsWith("docs/") || lower.endsWith(".md") || lower.endsWith(".rst");
    }

    private static boolean isTestPath(String path) {
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("/test/") || lower.contains("/tests/")
                || lower.contains(".test.") || lower.contains(".spec.");
    }

    private static boolean isBuildPath(String path) {
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        return lower.endsWith("pom.xml") || lower.endsWith("build.gradle")
                || lower.endsWith("build.gradle.kts") || lower.endsWith("package.json")
                || lower.endsWith("requirements.txt") || lower.endsWith("pyproject.toml");
    }

    private static String fileLabel(String path) {
        String fileName = Path.of(path).getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot).toLowerCase(java.util.Locale.ROOT) : fileName.toLowerCase(java.util.Locale.ROOT);
    }

    private static String literalPathspec(String path) {
        return ":(literal)" + path;
    }

    private static String messageOrDefault(String output, String fallback) {
        String message = output == null ? "" : output.strip();
        return message.isBlank() ? fallback : truncate(message, 2000);
    }

    private static String truncate(String value, int limit) {
        return value.length() <= limit ? value : value.substring(0, limit) + "… [truncated]";
    }

    private static String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private record ReviewGrant(
            UUID accountId,
            UUID projectId,
            int number,
            String headSha,
            String diffHash,
            Instant expiresAt) {
    }
}
