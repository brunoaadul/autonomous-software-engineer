package com.ase.application;

import com.ase.api.ProjectFileChangeRequest;
import com.ase.api.ProjectFileChangeResponse;
import com.ase.api.ProjectFileResponse;
import com.ase.api.RejectProjectFileChangeRequest;
import com.ase.domain.FileChangeAction;
import com.ase.domain.FileChangeStatus;
import com.ase.domain.Project;
import com.ase.domain.ProjectFileChange;
import com.ase.infrastructure.ProjectFileChangeRepository;
import com.ase.infrastructure.ProjectRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class ProjectFileService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProjectFileService.class);

    private final ProjectRepository projectRepository;
    private final ProjectFileChangeRepository fileChangeRepository;
    private final ProjectExecutionHistoryService historyService;
    private final Path workspaceRoot;

    public ProjectFileService(
            ProjectRepository projectRepository,
            ProjectFileChangeRepository fileChangeRepository,
            ProjectExecutionHistoryService historyService,
            @Value("${app.workspaces.root:${java.io.tmpdir}/ase-workspaces}") String workspaceRoot) {
        this.projectRepository = projectRepository;
        this.fileChangeRepository = fileChangeRepository;
        this.historyService = historyService;
        this.workspaceRoot = Path.of(workspaceRoot).toAbsolutePath().normalize();
    }

    @Transactional
    public ProjectFileChangeResponse write(UUID accountId, UUID projectId, ProjectFileChangeRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        Path target = resolveWorkspaceFile(projectId, request.path());
        String previous = target.toFile().isFile() ? readUtf8(target) : null;
        FileChangeAction action = previous == null ? FileChangeAction.CREATE : FileChangeAction.MODIFY;

        if (request.content() == null) {
            throw badRequest("File content is required.");
        }
        try {
            Files.createDirectories(target.getParent());
            Files.writeString(target, request.content(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The project file could not be written.");
        }

        ProjectFileChange change = new ProjectFileChange(
                project,
                normalizePath(request.path()),
                action,
                FileChangeStatus.APPLIED,
                previous,
                request.content());
        change.apply();
        ProjectFileChange saved = fileChangeRepository.save(change);
        recordFileChange(projectId, saved);
        return toResponse(saved);
    }

    @Transactional
    public List<ProjectFileChangeResponse> applyVerifiedRepair(
            UUID accountId,
            UUID projectId,
            List<VerifiedProjectFileChange> changes) {
        Project project = findOwnedProject(accountId, projectId);
        if (changes == null || changes.isEmpty() || changes.size() > 5) {
            throw badRequest("A repair must change between one and five source files.");
        }

        List<PreparedRepairChange> prepared = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        for (VerifiedProjectFileChange change : changes) {
            String normalized = normalizePath(change.path());
            if (!paths.add(normalized) || change.proposedContent() == null
                    || change.proposedContent().length() > 50000) {
                throw badRequest("The verified repair contains an invalid or duplicate file change.");
            }
            Path target = resolveWorkspaceFile(projectId, normalized);
            verifyNoSymlinkPath(projectId, target);
            String current = Files.isRegularFile(target) ? readUtf8(target) : null;
            if (!Objects.equals(current, change.expectedContent())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "A project file changed while the repair was being verified.");
            }
            prepared.add(new PreparedRepairChange(normalized, target, current, change.proposedContent()));
        }

        List<PreparedRepairChange> applied = new ArrayList<>();
        try {
            for (PreparedRepairChange change : prepared) {
                verifyNoSymlinkPath(projectId, change.target());
                String current = Files.isRegularFile(change.target()) ? readUtf8(change.target()) : null;
                if (!Objects.equals(current, change.previousContent())) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "A project file changed while the repair was being applied.");
                }
                Files.createDirectories(change.target().getParent());
                writeAtomically(change.target(), change.proposedContent());
                applied.add(change);
            }

            List<ProjectFileChangeResponse> responses = new ArrayList<>();
            for (PreparedRepairChange change : prepared) {
                FileChangeAction action = change.previousContent() == null
                        ? FileChangeAction.CREATE
                        : FileChangeAction.MODIFY;
                ProjectFileChange history = new ProjectFileChange(
                        project,
                        change.path(),
                        action,
                        FileChangeStatus.APPLIED,
                        change.previousContent(),
                        change.proposedContent());
                history.apply();
                ProjectFileChange saved = fileChangeRepository.save(history);
                recordFileChange(projectId, saved);
                responses.add(toResponse(saved));
            }
            return List.copyOf(responses);
        } catch (IOException | RuntimeException exception) {
            boolean restored = rollbackRepair(applied, exception);
            if (exception instanceof ResponseStatusException responseStatusException) {
                throw responseStatusException;
            }
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    restored
                            ? "The verified repair could not be applied; previous file contents were restored."
                            : "The verified repair could not be applied and some previous file contents could not be restored. Inspect the project workspace.",
                    exception);
        }
    }

    @Transactional
    public List<ProjectFileChangeResponse> applyVerifiedImplementation(
            UUID accountId,
            UUID projectId,
            List<VerifiedProjectFileChange> changes) {
        Project project = findOwnedProject(accountId, projectId);
        if (changes == null || changes.isEmpty() || changes.size() > 10) {
            throw badRequest("An implementation step must change between one and ten source or test files.");
        }

        List<PreparedRepairChange> prepared = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        int total = 0;
        for (VerifiedProjectFileChange change : changes) {
            String normalized = normalizePath(change.path());
            if (!isImplementationSource(normalized) || !paths.add(normalized)
                    || change.proposedContent() == null || change.proposedContent().contains("\0")
                    || change.proposedContent().length() > 50000) {
                throw badRequest("The implementation contains an invalid, duplicate, or unsupported file change.");
            }
            total += change.proposedContent().length();
            if (total > 100000) {
                throw badRequest("The implementation exceeds the total file change size limit.");
            }
            Path target = resolveWorkspaceFile(projectId, normalized);
            verifyNoSymlinkPath(projectId, target);
            String current = Files.isRegularFile(target) ? readUtf8(target) : null;
            if (!Objects.equals(current, change.expectedContent())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "A project file changed while the implementation was being verified.");
            }
            prepared.add(new PreparedRepairChange(normalized, target, current, change.proposedContent()));
        }

        List<PreparedRepairChange> applied = new ArrayList<>();
        try {
            for (PreparedRepairChange change : prepared) {
                verifyNoSymlinkPath(projectId, change.target());
                String current = Files.isRegularFile(change.target()) ? readUtf8(change.target()) : null;
                if (!Objects.equals(current, change.previousContent())) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "A project file changed while the implementation was being applied.");
                }
                Files.createDirectories(change.target().getParent());
                writeAtomically(change.target(), change.proposedContent());
                applied.add(change);
            }

            List<ProjectFileChangeResponse> responses = new ArrayList<>();
            for (PreparedRepairChange change : prepared) {
                FileChangeAction action = change.previousContent() == null
                        ? FileChangeAction.CREATE
                        : FileChangeAction.MODIFY;
                ProjectFileChange history = new ProjectFileChange(
                        project,
                        change.path(),
                        action,
                        FileChangeStatus.APPLIED,
                        change.previousContent(),
                        change.proposedContent());
                history.apply();
                ProjectFileChange saved = fileChangeRepository.save(history);
                recordFileChange(projectId, saved);
                responses.add(toResponse(saved));
            }
            return List.copyOf(responses);
        } catch (IOException | RuntimeException exception) {
            boolean restored = rollbackRepair(applied, exception);
            if (exception instanceof ResponseStatusException responseStatusException) {
                throw responseStatusException;
            }
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    restored
                            ? "The verified implementation could not be applied; previous file contents were restored."
                            : "The verified implementation could not be applied and some previous file contents could not be restored. Inspect the project workspace.",
                    exception);
        }
    }

    private static boolean isImplementationSource(String path) {
        String normalized = path.toLowerCase(java.util.Locale.ROOT);
        if (!normalized.startsWith("src/") || normalized.length() > 1024) {
            return false;
        }
        for (String segment : normalized.split("/")) {
            if (segment.isBlank() || segment.equals(".") || segment.equals("..")
                    || segment.startsWith(".") || segment.equals("node_modules")
                    || TestSandboxWorkspace.isSensitiveFile(segment)) {
                return false;
            }
        }
        String filename = Path.of(normalized).getFileName().toString();
        int extensionIndex = filename.lastIndexOf('.');
        if (extensionIndex < 0) {
            return false;
        }
        return Set.of(
                ".java", ".kt", ".js", ".jsx", ".ts", ".tsx", ".py", ".go", ".cs",
                ".html", ".css", ".sql").contains(filename.substring(extensionIndex));
    }

    @Transactional
    public void delete(UUID accountId, UUID projectId, String path) {
        Project project = findOwnedProject(accountId, projectId);
        Path target = resolveWorkspaceFile(projectId, path);
        if (!target.toFile().isFile()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Project file not found.");
        }
        String previous = readUtf8(target);
        try {
            Files.delete(target);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The project file could not be deleted.");
        }
        ProjectFileChange change = new ProjectFileChange(
                project,
                normalizePath(path),
                FileChangeAction.DELETE,
                FileChangeStatus.APPLIED,
                previous,
                null);
        change.apply();
        ProjectFileChange saved = fileChangeRepository.save(change);
        recordFileChange(projectId, saved);
    }

    @Transactional(readOnly = true)
    public ProjectFileResponse read(UUID accountId, UUID projectId, String path) {
        findOwnedProject(accountId, projectId);
        Path target = resolveWorkspaceFile(projectId, path);
        if (!target.toFile().isFile()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Project file not found.");
        }
        String content = readUtf8(target);
        try {
            return new ProjectFileResponse(normalizePath(path), content, false, Files.size(target));
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The project file could not be read.");
        }
    }

    @Transactional
    public ProjectFileChangeResponse propose(
            UUID accountId,
            UUID projectId,
            ProjectFileChangeRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        Path target = resolveWorkspaceFile(projectId, request.path());
        String previous = target.toFile().isFile() ? readUtf8(target) : null;
        FileChangeAction action = request.action();
        if (action == null) {
            action = previous == null ? FileChangeAction.CREATE : FileChangeAction.MODIFY;
        }
        if (action == FileChangeAction.DELETE) {
            if (previous == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Project file not found.");
            }
        } else if (request.content() == null) {
            throw badRequest("File content is required.");
        }
        ProjectFileChange change = new ProjectFileChange(
                project,
                normalizePath(request.path()),
                action,
                FileChangeStatus.PROPOSED,
                previous,
                action == FileChangeAction.DELETE ? null : request.content());
        ProjectFileChange saved = fileChangeRepository.save(change);
        recordFileChange(projectId, saved);
        return toResponse(saved);
    }

    @Transactional
    public ProjectFileChangeResponse applyProposal(
            UUID accountId,
            UUID projectId,
            UUID changeId) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectFileChange change = findOwnedChange(project, changeId);
        if (change.getStatus() != FileChangeStatus.PROPOSED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only proposed file changes can be applied.");
        }
        Path target = resolveWorkspaceFile(projectId, change.getPath());
        try {
            if (change.getAction() == FileChangeAction.DELETE) {
                if (!target.toFile().isFile()) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Project file not found.");
                }
                Files.delete(target);
            } else {
                Files.createDirectories(target.getParent());
                Files.writeString(target, change.getProposedContent(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The proposed file change could not be applied.");
        }
        change.apply();
        ProjectFileChange saved = fileChangeRepository.save(change);
        recordFileChange(projectId, saved);
        return toResponse(saved);
    }

    @Transactional
    public ProjectFileChangeResponse rejectProposal(
            UUID accountId,
            UUID projectId,
            UUID changeId,
            RejectProjectFileChangeRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectFileChange change = findOwnedChange(project, changeId);
        if (change.getStatus() != FileChangeStatus.PROPOSED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only proposed file changes can be rejected.");
        }
        change.reject(request.reason().trim());
        ProjectFileChange saved = fileChangeRepository.save(change);
        recordFileChange(projectId, saved);
        return toResponse(saved);
    }

    private void recordFileChange(UUID projectId, ProjectFileChange change) {
        historyService.recordProjectEvent(
                projectId,
                "FILE_CHANGE",
                change.getStatus().name(),
                change.getAction() + " " + change.getPath(),
                "file_change",
                change.getId());
    }

    @Transactional(readOnly = true)
    public List<ProjectFileChangeResponse> history(UUID accountId, UUID projectId) {
        Project project = findOwnedProject(accountId, projectId);
        return fileChangeRepository.findAllByProjectIdOrderByCreatedAtDesc(project.getId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private Project findOwnedProject(UUID accountId, UUID projectId) {
        return projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found."));
    }

    private ProjectFileChange findOwnedChange(Project project, UUID changeId) {
        ProjectFileChange change = fileChangeRepository.findById(changeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File change not found."));
        if (!change.getProject().getId().equals(project.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "File change not found.");
        }
        return change;
    }

    private Path resolveWorkspaceFile(UUID projectId, String requestPath) {
        String normalized = normalizePath(requestPath);
        Path root = workspaceRoot.resolve(projectId.toString()).normalize();
        Path target = root.resolve(normalized).normalize();
        if (!target.startsWith(root)) {
            throw badRequest("The file path must stay within the project workspace.");
        }
        Path relative = root.relativize(target);
        if (relative.toString().equals(".git") || relative.toString().startsWith(".git/")
                || relative.toString().contains("/.git/")) {
            throw badRequest("Git internals cannot be modified.");
        }
        return target;
    }

    private void verifyNoSymlinkPath(UUID projectId, Path target) {
        Path root = workspaceRoot.resolve(projectId.toString()).normalize();
        Path current = root;
        try {
            if (!Files.isDirectory(root) || Files.isSymbolicLink(root)) {
                throw badRequest("The project workspace is not a valid directory.");
            }
            for (Path segment : root.relativize(target)) {
                current = current.resolve(segment);
                if (Files.isSymbolicLink(current)) {
                    throw badRequest("Repairs cannot modify symbolic links.");
                }
            }
            Path existingParent = current.getParent();
            while (existingParent != null && !Files.exists(existingParent)) {
                existingParent = existingParent.getParent();
            }
            if (!target.startsWith(root) || existingParent == null
                    || !existingParent.toRealPath().startsWith(root.toRealPath())) {
                throw badRequest("The repair path must stay within the project workspace.");
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The repair path is invalid.", exception);
        }
    }

    private static void writeAtomically(Path target, String content) throws IOException {
        Path temporary = Files.createTempFile(target.getParent(), ".ase-repair-", ".tmp");
        try {
            if (Files.isRegularFile(target)) {
                Files.copy(target, temporary, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
            Files.writeString(
                    temporary,
                    content,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static boolean rollbackRepair(List<PreparedRepairChange> applied, Exception cause) {
        boolean restored = true;
        for (int index = applied.size() - 1; index >= 0; index--) {
            PreparedRepairChange change = applied.get(index);
            try {
                if (change.previousContent() == null) {
                    Files.deleteIfExists(change.target());
                } else {
                    writeAtomically(change.target(), change.previousContent());
                }
            } catch (IOException rollbackException) {
                restored = false;
                LOGGER.error("Could not restore project file {} after a repair apply failure.",
                        change.path(), rollbackException);
                cause.addSuppressed(rollbackException);
            }
        }
        return restored;
    }

    private record PreparedRepairChange(String path, Path target, String previousContent, String proposedContent) {
    }

    private static String normalizePath(String path) {
        if (path == null) {
            throw badRequest("A file path is required.");
        }
        String normalized = path.trim().replace('\\', '/');
        if (normalized.isEmpty() || normalized.startsWith("/")
                || normalized.contains("\0")
                || normalized.split("/").length == 0) {
            throw badRequest("The file path is invalid.");
        }
        for (String segment : normalized.split("/")) {
            if (segment.isBlank() || segment.equals("..")) {
                throw badRequest("The file path is invalid.");
            }
        }
        if (normalized.startsWith(".git/") || normalized.equals(".git")) {
            throw badRequest("Git internals cannot be modified.");
        }
        return normalized;
    }

    private static String readUtf8(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The project file could not be read.");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ProjectFileChangeResponse toResponse(ProjectFileChange change) {
        return new ProjectFileChangeResponse(
                change.getId(),
                change.getPath(),
                change.getAction(),
                change.getStatus(),
                change.getPreviousContent(),
                change.getProposedContent(),
                change.getReason(),
                change.getCreatedAt(),
                change.getResolvedAt());
    }
}
