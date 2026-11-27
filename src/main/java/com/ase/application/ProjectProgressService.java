package com.ase.application;

import com.ase.api.ProjectProgressResponse;
import com.ase.domain.Project;
import com.ase.domain.TaskStatus;
import com.ase.infrastructure.ProjectRepository;
import com.ase.infrastructure.ProjectTaskRepository;
import com.ase.infrastructure.ProjectTaskRepository.ProjectTaskStatusCount;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ProjectProgressService {

    private final ProjectRepository projectRepository;
    private final ProjectTaskRepository projectTaskRepository;

    public ProjectProgressService(
            ProjectRepository projectRepository,
            ProjectTaskRepository projectTaskRepository) {
        this.projectRepository = projectRepository;
        this.projectTaskRepository = projectTaskRepository;
    }

    @Transactional(readOnly = true)
    public ProjectProgressResponse get(UUID accountId, UUID projectId) {
        Project project = projectRepository.findByIdAndAccountId(projectId, accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Project not found."));
        Map<TaskStatus, Long> counts = new EnumMap<>(TaskStatus.class);
        List<ProjectTaskStatusCount> statusCounts =
                projectTaskRepository.countStatusesByProjectId(project.getId());
        for (ProjectTaskStatusCount statusCount : statusCounts) {
            counts.put(statusCount.getStatus(), statusCount.getTaskCount());
        }

        long submitted = count(counts, TaskStatus.SUBMITTED);
        long approved = count(counts, TaskStatus.APPROVED);
        long inProgress = count(counts, TaskStatus.IN_PROGRESS);
        long blocked = count(counts, TaskStatus.BLOCKED);
        long completed = count(counts, TaskStatus.COMPLETED);
        long rejected = count(counts, TaskStatus.REJECTED);
        long total = submitted + approved + inProgress + blocked + completed + rejected;
        int completionPercent = total == 0
                ? 0
                : (int) Math.round(completed * 100.0 / total);

        return new ProjectProgressResponse(
                projectId,
                total,
                submitted,
                approved,
                inProgress,
                blocked,
                completed,
                rejected,
                completionPercent);
    }

    private long count(Map<TaskStatus, Long> counts, TaskStatus status) {
        return counts.getOrDefault(status, 0L);
    }
}
