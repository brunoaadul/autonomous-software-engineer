package com.ase.api;

public record ProjectFileResponse(
        String path,
        String content,
        boolean directory,
        long size) {
}
