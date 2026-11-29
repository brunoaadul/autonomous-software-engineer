package com.ase.api;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record GitRestoreRequest(
        @NotEmpty @Size(max = 100) List<@Size(max = 1024) String> paths,
        @Size(max = 200) String sourceRevision,
        @AssertTrue boolean confirmDiscard) {
}
