package com.ase.infrastructure;

import com.ase.domain.ProjectTask;
import com.ase.domain.TaskStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ProjectTaskRepository extends JpaRepository<ProjectTask, UUID> {

    List<ProjectTask> findAllByProjectIdOrderByCreatedAtDesc(UUID projectId);

    @Query("""
            select t.status as status, count(t) as taskCount
            from ProjectTask t
            where t.project.id = :projectId
            group by t.status
            """)
    List<ProjectTaskStatusCount> countStatusesByProjectId(@Param("projectId") UUID projectId);

    interface ProjectTaskStatusCount {
        TaskStatus getStatus();

        long getTaskCount();
    }
}
