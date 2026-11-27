package com.ase.infrastructure;

import com.ase.domain.ProjectTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectTaskRepository extends JpaRepository<ProjectTask, UUID> {

    List<ProjectTask> findAllByProjectIdOrderByCreatedAtDesc(UUID projectId);
}
