package com.ase.application;

public record VerifiedProjectFileChange(String path, String expectedContent, String proposedContent) {
}
