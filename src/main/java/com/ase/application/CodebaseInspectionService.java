package com.ase.application;

import com.ase.api.CodebaseInspectionResponse;
import com.ase.api.RepositoryImportRequest;
import com.ase.domain.Project;
import com.ase.infrastructure.ProjectRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class CodebaseInspectionService {

    private final ProjectRepository projectRepository;
    private final Path workspaceRoot;

    public CodebaseInspectionService(
            ProjectRepository projectRepository,
            @Value("${app.workspaces.root:${java.io.tmpdir}/ase-workspaces}") String workspaceRoot) {
        this.projectRepository = projectRepository;
        this.workspaceRoot = Path.of(workspaceRoot).toAbsolutePath().normalize();
    }

    @Transactional(readOnly = true)
    public CodebaseInspectionResponse get(UUID accountId, UUID projectId) {
        Project project = findOwnedProject(accountId, projectId);
        return toResponse(project);
    }

    @Transactional
    public CodebaseInspectionResponse importRepository(
            UUID accountId,
            UUID projectId,
            RepositoryImportRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        String repositoryUrl = request.repositoryUrl().trim();
        validateRepositoryUrl(repositoryUrl);

        Path cloneDirectory = workspaceRoot.resolve(projectId.toString()).normalize();
        try {
            Files.createDirectories(workspaceRoot);
            deleteRecursively(cloneDirectory);
            Files.createDirectories(cloneDirectory);
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The codebase workspace could not be created.");
        }

        try {
            runClone(repositoryUrl, cloneDirectory);
            String revision = runRevision(cloneDirectory);
            String summary = inspectCodebase(cloneDirectory);
            project.setCodebaseInspection(repositoryUrl, revision, summary, Instant.now());
            projectRepository.save(project);
            return toResponse(project);
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "The repository could not be imported or inspected.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.GATEWAY_TIMEOUT,
                    "Repository import was interrupted.");
        }
    }

    private Project findOwnedProject(UUID accountId, UUID projectId) {
        return projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));
    }

    private void validateRepositoryUrl(String repositoryUrl) {
        try {
            URI uri = URI.create(repositoryUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Repository URL must be a public HTTPS URL.");
        }
    }

    private void runClone(String repositoryUrl, Path destination)
            throws IOException, InterruptedException {
        Process process = new ProcessBuilder(
                "git",
                "clone",
                "--depth",
                "1",
                repositoryUrl,
                destination.toString())
                .redirectErrorStream(true)
                .start();
        String output = readOutput(process);
        if (!process.waitFor(120, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new ResponseStatusException(
                    HttpStatus.GATEWAY_TIMEOUT,
                    "Repository import timed out.");
        }
        if (process.exitValue() != 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Git could not import this repository.");
        }
    }

    private String runRevision(Path repository)
            throws IOException, InterruptedException {
        Process process = new ProcessBuilder(
                "git",
                "-C",
                repository.toString(),
                "rev-parse",
                "--short",
                "HEAD")
                .redirectErrorStream(true)
                .start();
        String output = readOutput(process).trim();
        if (!process.waitFor(30, TimeUnit.SECONDS) || process.exitValue() != 0) {
            return "unknown";
        }
        return output;
    }

    private String readOutput(Process process) throws IOException {
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (output.length() < 4000) {
                    output.append(line).append('\n');
                }
            }
        }
        return output.toString();
    }

    private String inspectCodebase(Path root) throws IOException {
        List<String> languages = new ArrayList<>();
        List<String> frameworks = new ArrayList<>();
        List<String> directories = new ArrayList<>();
        int fileCount = 0;
        int sourceFileCount = 0;

        for (java.nio.file.Path path : Files.walk(root).filter(Files::isRegularFile).toList()) {
            if (isIgnoredPath(root, path)) {
                continue;
            }
            fileCount++;
            String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
            if (name.endsWith(".java")) add(languages, "Java"); 
            if (name.endsWith(".kt")) add(languages, "Kotlin");
            if (name.endsWith(".py")) add(languages, "Python");
            if (name.endsWith(".js") || name.endsWith(".jsx")) add(languages, "JavaScript");
            if (name.endsWith(".ts") || name.endsWith(".tsx")) add(languages, "TypeScript");
            if (name.endsWith(".cs")) add(languages, "C#");
            if (name.endsWith(".go")) add(languages, "Go");
            if (name.endsWith(".html") || name.endsWith(".css")) add(languages, "Web");
            if (name.endsWith(".java") || name.endsWith(".kt") || name.endsWith(".py")
                    || name.endsWith(".js") || name.endsWith(".ts") || name.endsWith(".cs")
                    || name.endsWith(".go")) {
                sourceFileCount++;
            }
            if (name.equals("pom.xml")) add(frameworks, "Maven");
            if (name.equals("build.gradle") || name.equals("build.gradle.kts")) add(frameworks, "Gradle");
            if (name.equals("package.json")) add(frameworks, "Node.js");
            if (name.equals("requirements.txt") || name.equals("pyproject.toml")) add(frameworks, "Python package");
        }

        Files.walk(root)
                .filter(Files::isDirectory)
                .filter(path -> !isIgnoredPath(root, path))
                .map(root::relativize)
                .filter(path -> !path.toString().isEmpty())
                .limit(100)
                .sorted()
                .forEach(path -> directories.add(path.toString().replace('\\', '/')));

        if (languages.isEmpty()) languages.add("Unknown");
        if (frameworks.isEmpty()) frameworks.add("Not detected");

        String directorySummary = directories.stream()
                .sorted(Comparator.naturalOrder())
                .limit(12)
                .reduce((left, right) -> left + ", " + right)
                .orElse("none");

        return "Languages: " + String.join(", ", languages)
                + ". Frameworks/build tools: " + String.join(", ", frameworks)
                + ". Files: " + fileCount
                + ", source files: " + sourceFileCount
                + ". Top directories: " + directorySummary + ".";
    }

    private boolean isIgnoredPath(Path root, Path path) {
        String relative = root.relativize(path).toString().replace('\\', '/').toLowerCase(Locale.ROOT);
        return relative.equals(".git") || relative.startsWith(".git/")
                || relative.contains("/.git/");
    }

    private void add(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    private void deleteRecursively(Path root) {
        if (root == null) {
            return;
        }
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path directory, IOException exception)
                        throws IOException {
                    Files.deleteIfExists(directory);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
        }
    }

    private static CodebaseInspectionResponse toResponse(Project project) {
        return new CodebaseInspectionResponse(
                project.getId(),
                project.getRepositoryUrl(),
                project.getRepositoryRevision(),
                project.getCodebaseSummary(),
                project.getCodebaseInspectedAt());
    }
}
