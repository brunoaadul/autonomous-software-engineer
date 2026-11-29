package com.ase.api;

import java.util.List;

public record GitOperationResponse(
        String operation,
        boolean succeeded,
        String message,
        List<String> conflicts,
        GitStatusResponse status) {
}
