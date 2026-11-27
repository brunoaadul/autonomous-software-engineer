package com.ase.application;

import com.ase.api.CreateProjectRequest;
import com.ase.api.ProjectResponse;
import com.ase.domain.Account;
import com.ase.domain.Project;
import com.ase.infrastructure.AccountRepository;
import com.ase.infrastructure.ProjectRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ProjectService {

    private final AccountRepository accountRepository;
    private final ProjectRepository projectRepository;

    public ProjectService(AccountRepository accountRepository, ProjectRepository projectRepository) {
        this.accountRepository = accountRepository;
        this.projectRepository = projectRepository;
    }

    @Transactional
    public ProjectResponse create(UUID accountId, CreateProjectRequest request) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account no longer exists."));
        Project project = projectRepository.save(new Project(
                account,
                request.name().trim(),
                request.description().trim(),
                request.objective().trim()));
        return toResponse(project);
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> list(UUID accountId) {
        return projectRepository.findAllByAccountIdOrderByCreatedAtDesc(accountId)
                .stream()
                .map(ProjectService::toResponse)
                .toList();
    }

    private static ProjectResponse toResponse(Project project) {
        return new ProjectResponse(
                project.getId(),
                project.getName(),
                project.getDescription(),
                project.getObjective(),
                project.getCreatedAt());
    }
}
