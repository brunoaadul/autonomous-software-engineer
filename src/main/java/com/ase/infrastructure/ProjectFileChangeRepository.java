package com.ase.infrastructure;

import com.ase.domain.ProjectFileChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectFileChangeRepository extends JpaRepository<ProjectFileChange, UUID> {
    List<ProjectFileChange> findAllByProjectIdOrderByCreatedAtDesc(UUID projectId);
}
