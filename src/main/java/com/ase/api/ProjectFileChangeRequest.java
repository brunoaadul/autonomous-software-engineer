package com.ase.api;

import com.ase.domain.FileChangeAction;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProjectFileChangeRequest(
        @NotBlank @Size(max = 1024) String path,
        @Size(max = 1000000) String content,
        FileChangeAction action) {
}
