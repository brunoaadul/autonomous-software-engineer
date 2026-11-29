package com.ase.infrastructure;

import com.ase.domain.Project;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    List<Project> findAllByAccountIdOrderByCreatedAtDesc(UUID accountId);

    Optional<Project> findByIdAndAccountId(UUID projectId, UUID accountId);

    List<Project> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
