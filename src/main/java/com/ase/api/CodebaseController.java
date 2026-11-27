package com.ase.api;

import com.ase.application.AuthPrincipal;
import com.ase.application.CodebaseInspectionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/codebase")
public class CodebaseController {

    private final CodebaseInspectionService codebaseInspectionService;

    public CodebaseController(CodebaseInspectionService codebaseInspectionService) {
        this.codebaseInspectionService = codebaseInspectionService;
    }

    @GetMapping
    public CodebaseInspectionResponse getInspection(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId) {
        return codebaseInspectionService.get(principal.accountId(), projectId);
    }

    @PutMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CodebaseInspectionResponse importRepository(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID projectId,
            @Valid @RequestBody RepositoryImportRequest request) {
        return codebaseInspectionService.importRepository(
                principal.accountId(),
                projectId,
                request);
    }
}
