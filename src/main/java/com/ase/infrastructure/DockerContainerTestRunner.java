package com.ase.infrastructure;

import com.ase.application.ContainerTestRunner;
import com.ase.domain.ProjectTestFramework;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.Set;

@Component
public class DockerContainerTestRunner implements ContainerTestRunner {

    private static final int MAX_OUTPUT_CHARACTERS = 200000;

    private final String dockerExecutable;
    private final String mavenImage;
    private final String gradleImage;
    private final String npmImage;
    private final Path mavenCache;
    private final Path gradleCache;
    private final Map<UUID, Process> processes = new ConcurrentHashMap<>();
    private final Map<UUID, String> containerNames = new ConcurrentHashMap<>();
    private final Set<UUID> cancelledRuns = ConcurrentHashMap.newKeySet();

    public DockerContainerTestRunner(
            @Value("${app.test-runner.docker-executable:docker}") String dockerExecutable,
            @Value("${app.test-runner.images.maven:maven:3.9.11-eclipse-temurin-25}") String mavenImage,
            @Value("${app.test-runner.images.gradle:gradle:9.2.1-jdk25}") String gradleImage,
            @Value("${app.test-runner.images.npm:node:24.11.1-bookworm}") String npmImage,
            @Value("${app.test-runner.maven-cache:${user.home}/.m2/repository}") String mavenCache,
            @Value("${app.test-runner.gradle-cache:${user.home}/.gradle/caches}") String gradleCache) {
        this.dockerExecutable = dockerExecutable;
        this.mavenImage = mavenImage;
        this.gradleImage = gradleImage;
        this.npmImage = npmImage;
        this.mavenCache = Path.of(mavenCache).toAbsolutePath().normalize();
        this.gradleCache = Path.of(gradleCache).toAbsolutePath().normalize();
    }

    @Override
    public TestProcessResult execute(
            UUID runId,
            Path workspace,
            String workingDirectory,
            ProjectTestFramework framework,
            int timeoutSeconds) {
        String name = "ase-test-" + runId;
        containerNames.put(runId, name);
        List<String> command = dockerCommand(runId, name, workspace, workingDirectory, framework);
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            processes.put(runId, process);
            if (cancelledRuns.contains(runId)) {
                stopContainer(name);
                process.destroyForcibly();
                return new TestProcessResult(null, "Test run cancelled.", false);
            }
            Process startedProcess = process;
            CompletableFuture<String> output = CompletableFuture.supplyAsync(
                    () -> readBounded(processOutput(startedProcess)));

            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                stopContainer(name);
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                return new TestProcessResult(null, output.get(10, TimeUnit.SECONDS), true);
            }
            return new TestProcessResult(process.exitValue(), output.get(10, TimeUnit.SECONDS), false);
        } catch (IOException exception) {
            return new TestProcessResult(null, "Docker could not start: " + safeMessage(exception), false);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            stopContainer(name);
            if (process != null) {
                process.destroyForcibly();
            }
            return new TestProcessResult(null, "Test execution was interrupted.", true);
        } catch (Exception exception) {
            stopContainer(name);
            if (process != null) {
                process.destroyForcibly();
            }
            return new TestProcessResult(null, "Test output could not be collected: " + safeMessage(exception), false);
        } finally {
            processes.remove(runId);
            containerNames.remove(runId);
            cancelledRuns.remove(runId);
        }
    }

    @Override
    public void cancel(UUID runId) {
        cancelledRuns.add(runId);
        String containerName = containerNames.get(runId);
        Process process = processes.get(runId);
        try {
            if (containerName != null && process != null) {
                stopContainer(containerName);
            }
        } finally {
            if (process != null) {
                process.destroyForcibly();
            }
        }
    }

    List<String> dockerCommand(
            UUID runId,
            String name,
            Path workspace,
            String workingDirectory,
            ProjectTestFramework framework) {
        List<String> command = new ArrayList<>(List.of(
                dockerExecutable,
                "run",
                "--rm",
                "--pull=never",
                "--name", name,
                "--network=none",
                "--read-only",
                "--cap-drop=ALL",
                "--security-opt=no-new-privileges",
                "--pids-limit=128",
                "--memory=1g",
                "--cpus=1",
                "--tmpfs=/tmp:rw,nosuid,nodev,size=1g",
                "--user=1000:1000",
                "--mount", "type=bind,source=" + dockerPath(workspace) + ",target=/workspace",
                "--workdir", workingDirectory.isBlank()
                        ? "/workspace"
                        : "/workspace/" + workingDirectory));

        if (framework == ProjectTestFramework.MAVEN && Files.isDirectory(mavenCache)) {
            command.addAll(List.of("--mount",
                    "type=bind,source=" + dockerPath(mavenCache) + ",target=/opt/maven-cache,readonly"));
        } else if (framework == ProjectTestFramework.GRADLE && Files.isDirectory(gradleCache)) {
            command.addAll(List.of("--mount",
                    "type=bind,source=" + dockerPath(gradleCache) + ",target=/opt/gradle-cache,readonly"));
            command.addAll(List.of("--env", "GRADLE_USER_HOME=/opt/gradle-cache"));
        }

        String image = switch (framework) {
            case MAVEN -> mavenImage;
            case GRADLE -> gradleImage;
            case NPM -> npmImage;
        };
        command.addAll(List.of("--env", "HOME=/tmp/home", "--entrypoint", "/bin/sh"));
        command.add(image);
        command.addAll(List.of("-c"));
        switch (framework) {
            case MAVEN -> command.add(
                    "mkdir -p /tmp/home && if [ -d /opt/maven-cache ]; then "
                            + "mvn -o -B -Dmaven.repo.local=/opt/maven-cache test; "
                            + "else mvn -o -B test; fi");
            case GRADLE -> command.add(
                    "mkdir -p /tmp/home/.gradle && "
                            + "if [ -d /opt/gradle-cache ]; then "
                            + "cp -R /opt/gradle-cache/. /tmp/home/.gradle/; fi && "
                            + "gradle --gradle-user-home /tmp/home/.gradle test --offline --no-daemon");
            case NPM -> command.add("mkdir -p /tmp/home && npm test");
        }
        return command;
    }

    private void stopContainer(String name) {
        try {
            Process stop = new ProcessBuilder(dockerExecutable, "stop", "--time", "2", name).start();
            if (!stop.waitFor(5, TimeUnit.SECONDS)) {
                stop.destroyForcibly();
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Docker could not stop the test container.", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static InputStream processOutput(Process process) {
        return process.getInputStream();
    }

    private static String readBounded(InputStream stream) {
        StringBuilder output = new StringBuilder();
        boolean truncated = false;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                int remaining = MAX_OUTPUT_CHARACTERS - output.length();
                if (remaining > 0) {
                    output.append(buffer, 0, Math.min(remaining, read));
                }
                if (read > remaining) {
                    truncated = true;
                }
            }
        } catch (IOException exception) {
            return output + "\n[unable to read remaining output: " + safeMessage(exception) + "]";
        }
        if (truncated) {
            output.append("\n[output truncated]");
        }
        return output.toString();
    }

    private static String dockerPath(Path path) {
        return path.toAbsolutePath().normalize().toString().replace('\\', '/');
    }

    private static String safeMessage(Exception exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }
}
