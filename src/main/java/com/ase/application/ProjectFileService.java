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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;

@Service
public class ProjectFileService {

    private final ProjectRepository projectRepository;
    private final ProjectFileChangeRepository fileChangeRepository;
    private final Path workspaceRoot;

    public ProjectFileService(
            ProjectRepository projectRepository,
            ProjectFileChangeRepository fileChangeRepository,
            @Value("${app.workspaces.root:${java.io.tmpdir}/ase-workspaces}") String workspaceRoot) {
        this.projectRepository = projectRepository;
        this.fileChangeRepository = fileChangeRepository;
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
        return toResponse(fileChangeRepository.save(change));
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
        fileChangeRepository.save(change);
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
        return toResponse(fileChangeRepository.save(change));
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
        return toResponse(fileChangeRepository.save(change));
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
        return toResponse(fileChangeRepository.save(change));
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
