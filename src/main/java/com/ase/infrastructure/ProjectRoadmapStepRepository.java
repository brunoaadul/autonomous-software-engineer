package com.ase.infrastructure;

import com.ase.domain.ProjectRoadmapStep;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRoadmapStepRepository extends JpaRepository<ProjectRoadmapStep, UUID> {

    @EntityGraph(attributePaths = "dependencies")
    List<ProjectRoadmapStep> findAllByTaskIdOrderBySequenceNumberAsc(UUID taskId);

    @EntityGraph(attributePaths = "dependencies")
    Optional<ProjectRoadmapStep> findByIdAndTaskId(UUID id, UUID taskId);
}
