package com.ase.api;

import java.util.List;

public record GitStatusResponse(
        boolean initialized,
        String branch,
        boolean dirty,
        boolean merging,
        int ahead,
        int behind,
        List<String> stagedFiles,
        List<String> modifiedFiles,
        List<String> untrackedFiles,
        List<String> conflictedFiles,
        List<String> localBranches,
        List<String> remotes) {
}
