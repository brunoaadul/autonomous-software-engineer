package com.ase.infrastructure;

import com.ase.domain.ProjectTestRepair;
import com.ase.domain.ProjectTestRepairStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectTestRepairRepository extends JpaRepository<ProjectTestRepair, UUID> {

    @EntityGraph(attributePaths = {
            "project",
            "task",
            "failedTestRun",
            "failedTestRun.project",
            "failedTestRun.task"
    })
    Optional<ProjectTestRepair> findRepairWithRelatedEntitiesById(UUID id);

    List<ProjectTestRepair> findAllByProjectIdAndTaskIdAndFailedTestRunIdOrderByCreatedAtDesc(
            UUID projectId,
            UUID taskId,
            UUID failedTestRunId);

    boolean existsByProjectIdAndFixSignatureAndStatusIn(
            UUID projectId,
            String fixSignature,
            Collection<ProjectTestRepairStatus> statuses);
}
