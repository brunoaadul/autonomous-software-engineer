package com.ase.application;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Set;

final class TestSandboxWorkspace {

    private static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;
    private static final int MAX_FILES = 50000;

    private TestSandboxWorkspace() {
    }

    static void copy(Path source, Path destination) throws IOException {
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
                if (bytes[0] > MAX_BYTES || files[0] > MAX_FILES) {
                    throw new IOException("Project workspace exceeds the test sandbox copy limits.");
                }
                Files.copy(file, destination.resolve(source.relativize(file)));
                return FileVisitResult.CONTINUE;
            }
        });
    }

    static void delete(Path root) throws IOException {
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

    static boolean isSensitiveFile(String name) {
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

    private static boolean isSensitiveDirectory(String name) {
        return Set.of(".git", ".ssh", ".aws", ".azure").contains(name.toLowerCase(java.util.Locale.ROOT));
    }
}
