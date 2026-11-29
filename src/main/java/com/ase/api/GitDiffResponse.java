package com.ase.api;

public record GitDiffResponse(
        boolean staged,
        String diff,
        boolean truncated) {
}
