package com.ase.infrastructure;

import com.ase.domain.ProjectTaskStatusEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectTaskStatusEventRepository extends JpaRepository<ProjectTaskStatusEvent, UUID> {

    List<ProjectTaskStatusEvent> findAllByTaskIdOrderByCreatedAtAsc(UUID taskId);
}
