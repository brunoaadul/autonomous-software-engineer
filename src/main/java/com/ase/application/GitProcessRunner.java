package com.ase.application;

import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Component
public class GitProcessRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(GitProcessRunner.class);
    private static final int MAX_OUTPUT_CHARACTERS = 1_000_000;
    private static final Pattern CREDENTIAL_URL = Pattern.compile("(?i)(https?://)[^\\s/@]+@");

    public Result run(Path workingDirectory, List<String> command, int timeoutSeconds)
            throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(configureCommand(command))
                .directory(workingDirectory.toFile())
                .redirectErrorStream(true);
        builder.environment().entrySet().removeIf(entry ->
                entry.getKey().toUpperCase(Locale.ROOT).matches(
                        ".*(SECRET|TOKEN|PASSWORD|API_KEY|PRIVATE_KEY|STRIPE).*"));
        builder.environment().put("GIT_TERMINAL_PROMPT", "0");
        builder.environment().put("GIT_OPTIONAL_LOCKS", "0");
        builder.environment().put("GCM_INTERACTIVE", "Never");
        builder.environment().put("GH_PROMPT_DISABLED", "1");

        Process process = builder.start();
        StringBuilder captured = new StringBuilder();
        boolean[] truncated = {false};
        Thread outputReader = Thread.ofVirtual().start(() -> capture(process, captured, truncated));
        boolean completed = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        if (!completed) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
            process.waitFor(5, TimeUnit.SECONDS);
        }
        outputReader.join(250);
        if (outputReader.isAlive()) {
            try {
                process.getInputStream().close();
            } catch (IOException exception) {
                LOGGER.warn("Could not close the completed Git process output stream.", exception);
            }
            outputReader.join(250);
        }
        if (outputReader.isAlive()) {
            outputReader.interrupt();
        }
        return new Result(
                completed ? process.exitValue() : -1,
                completed,
                truncated[0],
                redact(captured.toString()));
    }

    private static List<String> configureCommand(List<String> command) {
        if (!command.get(0).equals("git")) {
            return command;
        }
        List<String> configured = new ArrayList<>(command.size() + 6);
        configured.add("git");
        configured.addAll(List.of(
                "-c", "core.fsmonitor=false",
                "-c", "maintenance.auto=false",
                "-c", "gc.auto=0"));
        configured.addAll(command.subList(1, command.size()));
        return configured;
    }

    private static void capture(Process process, StringBuilder output, boolean[] truncated) {
        try (InputStreamReader reader = new InputStreamReader(
                process.getInputStream(), StandardCharsets.UTF_8)) {
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                synchronized (output) {
                    int remaining = MAX_OUTPUT_CHARACTERS - output.length();
                    if (remaining > 0) {
                        output.append(buffer, 0, Math.min(remaining, count));
                    }
                    if (count > remaining) {
                        truncated[0] = true;
                    }
                }
            }
        } catch (IOException ignored) {
            // The process may close its output stream while being terminated.
        }
    }

    private static String redact(String output) {
        return CREDENTIAL_URL.matcher(output).replaceAll("$1[redacted]@");
    }

    public record Result(int exitCode, boolean completed, boolean truncated, String output) {
    }
}
