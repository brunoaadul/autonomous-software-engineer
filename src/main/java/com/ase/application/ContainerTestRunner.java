package com.ase.application;

import com.ase.domain.ProjectTestFramework;

import java.nio.file.Path;
import java.util.UUID;

public interface ContainerTestRunner {

    TestProcessResult execute(
            UUID runId,
            Path workspace,
            String workingDirectory,
            ProjectTestFramework framework,
            int timeoutSeconds);

    void cancel(UUID runId);

    record TestProcessResult(Integer exitCode, String output, boolean timedOut) {
    }
}
