package com.ase.infrastructure;

import com.ase.domain.ProjectCommandExecution;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectCommandExecutionRepository extends JpaRepository<ProjectCommandExecution, UUID> {
    List<ProjectCommandExecution> findAllByProjectIdAndTaskIdOrderByStartedAtDesc(UUID projectId, UUID taskId);
}
