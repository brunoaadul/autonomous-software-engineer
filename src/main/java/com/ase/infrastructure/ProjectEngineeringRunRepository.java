package com.ase.infrastructure;

import com.ase.domain.ProjectEngineeringRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectEngineeringRunRepository extends JpaRepository<ProjectEngineeringRun, UUID> {

    List<ProjectEngineeringRun> findAllByProject_IdAndTask_IdOrderByStartedAtDesc(
            UUID projectId,
            UUID taskId);
}
