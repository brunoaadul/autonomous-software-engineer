package com.ase.infrastructure;

import com.ase.domain.ProjectTestFramework;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DockerContainerTestRunnerTest {

    @Test
    void launchesFixedTestCommandsInNetworkDisabledResourceLimitedContainers() {
        DockerContainerTestRunner runner = new DockerContainerTestRunner(
                "docker",
                "maven:3.9.11-eclipse-temurin-25",
                "gradle:9.2.1-jdk25",
                "node:24.11.1-bookworm",
                Path.of("missing-maven-cache").toString(),
                Path.of("missing-gradle-cache").toString());

        List<String> command = runner.dockerCommand(
                UUID.randomUUID(),
                "ase-test-example",
                Path.of("C:\\workspace\\sandbox"),
                "backend",
                ProjectTestFramework.MAVEN);

        assertTrue(command.contains("--network=none"));
        assertTrue(command.contains("--read-only"));
        assertTrue(command.contains("--cap-drop=ALL"));
        assertTrue(command.contains("--pids-limit=128"));
        assertTrue(command.contains("maven:3.9.11-eclipse-temurin-25"));
        assertTrue(command.contains("/workspace/backend"));
        assertTrue(command.contains("mkdir -p /tmp/home && if [ -d /opt/maven-cache ]; then "
                + "mvn -o -B -Dmaven.repo.local=/opt/maven-cache test; else mvn -o -B test; fi"));
    }
}
