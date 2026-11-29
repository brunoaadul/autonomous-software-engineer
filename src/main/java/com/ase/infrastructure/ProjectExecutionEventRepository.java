package com.ase.infrastructure;

import com.ase.domain.ProjectExecutionEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectExecutionEventRepository extends JpaRepository<ProjectExecutionEvent, UUID> {

    List<ProjectExecutionEvent> findAllByProject_IdAndTask_IdOrderByCreatedAtDesc(
            UUID projectId,
            UUID taskId,
            Pageable pageable);

    List<ProjectExecutionEvent> findAllByProject_IdAndTaskIsNullOrderByCreatedAtDesc(
            UUID projectId,
            Pageable pageable);
}
