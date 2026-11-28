package com.ase.application;

import com.ase.api.ProjectTestRunResponse;
import com.ase.api.StartProjectTestRunRequest;
import com.ase.domain.Project;
import com.ase.domain.ProjectTask;
import com.ase.domain.ProjectTestFramework;
import com.ase.domain.ProjectTestRun;
import com.ase.domain.ProjectTestRunStatus;
import com.ase.domain.TaskStatus;
import com.ase.infrastructure.ProjectRepository;
import com.ase.infrastructure.ProjectTaskRepository;
import com.ase.infrastructure.ProjectTestRunRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import jakarta.annotation.PreDestroy;

@Service
public class ProjectTestService {

    private static final long MAX_SANDBOX_BYTES = 2L * 1024 * 1024 * 1024;
    private static final int MAX_SANDBOX_FILES = 50000;

    private final ProjectRepository projectRepository;
    private final ProjectTaskRepository projectTaskRepository;
    private final ProjectTestRunRepository testRunRepository;
    private final ContainerTestRunner containerTestRunner;
    private final Path workspaceRoot;
    private final Path sandboxRoot;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Set<UUID> cancelledRuns = ConcurrentHashMap.newKeySet();
    private final Set<UUID> activeRuns = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, Object> runLocks = new ConcurrentHashMap<>();

    public ProjectTestService(
            ProjectRepository projectRepository,
            ProjectTaskRepository projectTaskRepository,
            ProjectTestRunRepository testRunRepository,
            ContainerTestRunner containerTestRunner,
            @Value("${app.workspaces.root:${java.io.tmpdir}/ase-workspaces}") String workspaceRoot,
            @Value("${app.test-runner.sandbox-root:${java.io.tmpdir}/ase-test-sandboxes}") String sandboxRoot) {
        this.projectRepository = projectRepository;
        this.projectTaskRepository = projectTaskRepository;
        this.testRunRepository = testRunRepository;
        this.containerTestRunner = containerTestRunner;
        this.workspaceRoot = Path.of(workspaceRoot).toAbsolutePath().normalize();
        this.sandboxRoot = Path.of(sandboxRoot).toAbsolutePath().normalize();
    }

    @Transactional
    public ProjectTestRunResponse start(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            StartProjectTestRunRequest request) {
        Project project = findOwnedProject(accountId, projectId);
        ProjectTask task = findOwnedTask(project, taskId);
        if (task.getStatus() != TaskStatus.APPROVED && task.getStatus() != TaskStatus.IN_PROGRESS) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Tests can only run for approved or active tasks.");
        }

        String workingDirectory = normalizeWorkingDirectory(request.workingDirectory());
        Path projectWorkspace = workspaceRoot.resolve(projectId.toString()).normalize();
        if (!projectWorkspace.startsWith(workspaceRoot) || !Files.isDirectory(projectWorkspace)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Import a repository before running tests.");
        }
        Path testDirectory = projectWorkspace.resolve(workingDirectory).normalize();
        if (!testDirectory.startsWith(projectWorkspace) || !Files.isDirectory(testDirectory)
                || !isContainedDirectory(projectWorkspace, testDirectory)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The test working directory is invalid.");
        }
        requireBuildManifest(testDirectory, request.framework());

        ProjectTestRun run = testRunRepository.save(new ProjectTestRun(
                project,
                task,
                request.framework(),
                workingDirectory,
                request.timeoutSeconds()));
        UUID runId = run.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                executor.submit(() -> execute(runId, projectId));
            }
        });
        return toResponse(run);
    }

    @Transactional(readOnly = true)
    public ProjectTestRunResponse get(
            UUID accountId,
            UUID projectId,
            UUID taskId,
            UUID runId) {
        Project project = findOwnedProject(accountId, projectId);
        findOwnedTask(project, taskId);
        return toResponse(findOwnedRun(project, taskId, runId));
    }

    @Transactional(readOnly = true)
    public List<ProjectTestRunResponse> list(UUID accountId, UUID projectId, UUID taskId) {
        Project project = findOwnedProject(accountId, projectId);
        findOwnedTask(project, taskId);
        return testRunRepository.findAllByProjectIdAndTaskIdOrderByStartedAtDesc(projectId, taskId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ProjectTestRunResponse cancel(UUID accountId, UUID projectId, UUID taskId, UUID runId) {
        Project project = findOwnedProject(accountId, projectId);
        findOwnedTask(project, taskId);
        Object lock = runLocks.computeIfAbsent(runId, ignored -> new Object());
        synchronized (lock) {
            ProjectTestRun run = findOwnedRun(project, taskId, runId);
            if (run.getStatus() != ProjectTestRunStatus.QUEUED
                    && run.getStatus() != ProjectTestRunStatus.RUNNING) {
                if (!activeRuns.contains(runId)) {
                    runLocks.remove(runId, lock);
                }
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Only queued or running test runs can be cancelled.");
            }
            cancelledRuns.add(runId);
            RuntimeException cancellationFailure = null;
            if (activeRuns.contains(runId)) {
                try {
                    containerTestRunner.cancel(runId);
                } catch (RuntimeException exception) {
                    cancellationFailure = exception;
                }
            }
            ProjectTestRunStatus status = cancellationFailure == null
                    ? ProjectTestRunStatus.CANCELLED
                    : ProjectTestRunStatus.ERROR;
            String output = cancellationFailure == null
                    ? "Test run cancelled."
                    : "Test cancellation failed: " + safeMessage(cancellationFailure);
            run.complete(status, null, null, null, null, null, output);
            ProjectTestRunResponse response = toResponse(testRunRepository.save(run));
            return response;
        }
    }

    private void execute(UUID runId, UUID projectId) {
        Object lock = runLocks.computeIfAbsent(runId, ignored -> new Object());
        ProjectTestRun run = null;
        Path sandbox = null;
        try {
            synchronized (lock) {
                run = testRunRepository.findById(runId).orElse(null);
                if (run == null || cancelledRuns.contains(runId)) {
                    return;
                }
                run.start();
                testRunRepository.save(run);
            }
            Files.createDirectories(sandboxRoot);
            sandbox = Files.createTempDirectory(sandboxRoot, "run-" + runId + "-");
            Path source = workspaceRoot.resolve(projectId.toString()).normalize();
            copyWorkspace(source, sandbox);

            synchronized (lock) {
                if (cancelledRuns.contains(runId)) {
                    return;
                }
                activeRuns.add(runId);
            }
            ContainerTestRunner.TestProcessResult result = containerTestRunner.execute(
                    runId,
                    sandbox,
                    run.getWorkingDirectory(),
                    run.getFramework(),
                    run.getTimeoutSeconds());

            TestCounts counts = readTestCounts(sandbox, run.getFramework());
            String output = result.output();
            if (counts.warning() != null) {
                output = appendOutput(output, counts.warning());
            }
            ProjectTestRunStatus status;
            if (result.timedOut()) {
                status = ProjectTestRunStatus.TIMED_OUT;
            } else if (result.exitCode() == null) {
                status = ProjectTestRunStatus.ERROR;
            } else {
                status = result.exitCode() == 0 ? ProjectTestRunStatus.PASSED : ProjectTestRunStatus.FAILED;
            }
            synchronized (lock) {
                if (cancelledRuns.contains(runId)) {
                    return;
                }
                run.complete(status, result.exitCode(), counts.tests(), counts.failures(), counts.errors(),
                        counts.skipped(), output);
                testRunRepository.save(run);
            }
        } catch (IOException exception) {
            completeWithError(runId, lock, run, "The disposable test workspace could not be prepared: "
                    + safeMessage(exception));
        } catch (RuntimeException exception) {
            completeWithError(runId, lock, run, "Test execution failed: " + safeMessage(exception));
        } finally {
            activeRuns.remove(runId);
            if (sandbox != null) {
                try {
                    deleteWorkspace(sandbox);
                } catch (IOException exception) {
                    synchronized (lock) {
                        ProjectTestRun current = testRunRepository.findById(runId).orElse(run);
                        if (current != null) {
                            current.complete(
                                    ProjectTestRunStatus.ERROR,
                                    current.getExitCode(),
                                    current.getTestCount(),
                                    current.getFailureCount(),
                                    current.getErrorCount(),
                                    current.getSkippedCount(),
                                    appendOutput(current.getOutput(),
                                            "The disposable test workspace could not be removed: "
                                                    + safeMessage(exception)));
                            testRunRepository.save(current);
                        }
                    }
                }
            }
            synchronized (lock) {
                cancelledRuns.remove(runId);
                runLocks.remove(runId, lock);
            }
        }
    }

    private void completeWithError(UUID runId, Object lock, ProjectTestRun run, String message) {
        if (run == null) {
            return;
        }
        synchronized (lock) {
            if (cancelledRuns.contains(runId)) {
                return;
            }
            run.complete(
                    ProjectTestRunStatus.ERROR,
                    null,
                    null,
                    null,
                    null,
                    null,
                    message);
            testRunRepository.save(run);
        }
    }

    private static void copyWorkspace(Path source, Path destination) throws IOException {
        if (!source.toRealPath().equals(source.toAbsolutePath().normalize())) {
            throw new IOException("The project workspace must not be a symbolic link.");
        }
        long[] bytes = {0};
        int[] files = {0};
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes)
                    throws IOException {
                if (attributes.isSymbolicLink()) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                if (!directory.equals(source) && isSensitiveDirectory(directory.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(destination.resolve(source.relativize(directory)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                if (attributes.isSymbolicLink() || !attributes.isRegularFile()
                        || isSensitiveFile(file.getFileName().toString())) {
                    return FileVisitResult.CONTINUE;
                }
                bytes[0] += attributes.size();
                files[0]++;
                if (bytes[0] > MAX_SANDBOX_BYTES || files[0] > MAX_SANDBOX_FILES) {
                    throw new IOException("Project workspace exceeds the test sandbox copy limits.");
                }
                Files.copy(file, destination.resolve(source.relativize(file)));
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static boolean isSensitiveDirectory(String name) {
        return Set.of(".git", ".ssh", ".aws", ".azure").contains(name.toLowerCase(java.util.Locale.ROOT));
    }

    private static boolean isSensitiveFile(String name) {
        String normalized = name.toLowerCase(java.util.Locale.ROOT);
        if (normalized.equals(".env.example")) {
            return false;
        }
        return normalized.equals(".env")
                || normalized.startsWith(".env.")
                || normalized.equals(".npmrc")
                || normalized.equals(".netrc")
                || normalized.equals("settings.xml")
                || normalized.equals("gradle.properties")
                || normalized.startsWith("credentials")
                || normalized.startsWith("id_rsa")
                || normalized.endsWith(".pem")
                || normalized.endsWith(".key")
                || normalized.endsWith(".p12")
                || normalized.endsWith(".pfx")
                || normalized.endsWith(".jks");
    }

    private static TestCounts readTestCounts(Path sandbox, ProjectTestFramework framework) {
        List<Path> reports;
        try (var paths = Files.walk(sandbox)) {
            reports = paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().startsWith("TEST-")
                            && path.getFileName().toString().endsWith(".xml"))
                    .filter(path -> !path.toString().contains("\\node_modules\\")
                            && !path.toString().contains("/node_modules/"))
                    .toList();
        } catch (IOException exception) {
            return TestCounts.empty("Test result files could not be located: " + safeMessage(exception));
        }
        if (reports.isEmpty() && framework == ProjectTestFramework.NPM) {
            return TestCounts.empty();
        }

        int tests = 0;
        int failures = 0;
        int errors = 0;
        int skipped = 0;
        try {
            for (Path report : reports) {
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
                factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
                NodeList suites = factory.newDocumentBuilder().parse(report.toFile())
                        .getElementsByTagName("testsuite");
                for (int index = 0; index < suites.getLength(); index++) {
                    Element suite = (Element) suites.item(index);
                    tests += integerAttribute(suite, "tests");
                    failures += integerAttribute(suite, "failures");
                    errors += integerAttribute(suite, "errors");
                    skipped += integerAttribute(suite, "skipped");
                }
            }
        } catch (ParserConfigurationException | SAXException | IOException | NumberFormatException exception) {
            return TestCounts.empty("Test result XML could not be parsed: " + safeMessage(exception));
        }
        return new TestCounts(tests, failures, errors, skipped, null);
    }

    private static int integerAttribute(Element element, String attribute) {
        String value = element.getAttribute(attribute);
        return value.isBlank() ? 0 : Integer.parseInt(value);
    }

    private static void deleteWorkspace(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException exception) throws IOException {
                Files.deleteIfExists(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void requireBuildManifest(Path directory, ProjectTestFramework framework) {
        List<String> manifests = switch (framework) {
            case MAVEN -> List.of("pom.xml");
            case GRADLE -> List.of("build.gradle", "build.gradle.kts");
            case NPM -> List.of("package.json");
        };
        if (manifests.stream().noneMatch(name -> Files.isRegularFile(directory.resolve(name)))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "The selected test framework has no build manifest in the requested directory.");
        }
    }

    private static boolean isContainedDirectory(Path root, Path candidate) {
        try {
            return candidate.toRealPath().startsWith(root.toRealPath());
        } catch (IOException exception) {
            return false;
        }
    }

    private static String normalizeWorkingDirectory(String value) {
        if (value == null || value.isBlank() || value.trim().equals(".")) {
            return "";
        }
        String normalized = value.trim().replace('\\', '/');
        if (normalized.startsWith("/") || normalized.contains("\0")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Working directory must be relative.");
        }
        for (String segment : normalized.split("/")) {
            if (segment.isBlank() || segment.equals(".") || segment.equals("..")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Working directory is invalid.");
            }
        }
        return normalized;
    }

    private Project findOwnedProject(UUID accountId, UUID projectId) {
        return projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found."));
    }

    private ProjectTask findOwnedTask(Project project, UUID taskId) {
        ProjectTask task = projectTaskRepository.findById(taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found."));
        if (!task.getProject().getId().equals(project.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found.");
        }
        return task;
    }

    private ProjectTestRun findOwnedRun(Project project, UUID taskId, UUID runId) {
        ProjectTestRun run = testRunRepository.findById(runId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Test run not found."));
        if (!run.getProject().getId().equals(project.getId())
                || !run.getTask().getId().equals(taskId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Test run not found.");
        }
        return run;
    }

    private ProjectTestRunResponse toResponse(ProjectTestRun run) {
        return new ProjectTestRunResponse(
                run.getId(),
                run.getTask().getId(),
                run.getFramework(),
                run.getStatus(),
                run.getExitCode(),
                run.getTestCount(),
                run.getFailureCount(),
                run.getErrorCount(),
                run.getSkippedCount(),
                run.getOutput(),
                run.getWorkingDirectory(),
                run.getTimeoutSeconds(),
                run.getStartedAt(),
                run.getCompletedAt());
    }

    private static String safeMessage(Exception exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }

    private static String appendOutput(String output, String message) {
        return output == null || output.isBlank() ? message : output + "\n" + message;
    }

    @PreDestroy
    void stopExecutor() {
        executor.shutdownNow();
    }

    private record TestCounts(
            Integer tests,
            Integer failures,
            Integer errors,
            Integer skipped,
            String warning) {
        static TestCounts empty() {
            return new TestCounts(null, null, null, null, null);
        }

        static TestCounts empty(String warning) {
            return new TestCounts(null, null, null, null, warning);
        }
    }
}
