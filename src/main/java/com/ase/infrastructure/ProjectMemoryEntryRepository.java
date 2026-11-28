package com.ase.infrastructure;

import com.ase.domain.ProjectMemoryEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProjectMemoryEntryRepository extends JpaRepository<ProjectMemoryEntry, UUID> {

    List<ProjectMemoryEntry> findAllByProjectIdOrderByCreatedAtDesc(UUID projectId);

    List<ProjectMemoryEntry> findTop20ByProjectIdOrderByCreatedAtDesc(UUID projectId);
}
