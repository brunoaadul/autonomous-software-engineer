package com.ase.infrastructure;

import com.ase.domain.ProjectTestRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectTestRunRepository extends JpaRepository<ProjectTestRun, UUID> {
    List<ProjectTestRun> findAllByProjectIdAndTaskIdOrderByStartedAtDesc(UUID projectId, UUID taskId);
}
