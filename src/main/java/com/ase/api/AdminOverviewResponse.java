package com.ase.api;

public record AdminOverviewResponse(
        long totalAccounts,
        long enabledAccounts,
        long totalProjects,
        String activeProvider,
        boolean encryptionConfigured) {
}
