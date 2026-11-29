CREATE TABLE project_roadmap_steps (
    id UUID PRIMARY KEY,
    task_id UUID NOT NULL REFERENCES project_tasks(id) ON DELETE CASCADE,
    sequence_number INTEGER NOT NULL,
    description VARCHAR(2000) NOT NULL,
    priority VARCHAR(20) NOT NULL,
    estimated_hours INTEGER NOT NULL CHECK (estimated_hours > 0),
    status VARCHAR(20) NOT NULL,
    status_reason VARCHAR(2000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_project_roadmap_steps_task_sequence UNIQUE (task_id, sequence_number)
);

CREATE TABLE project_roadmap_step_dependencies (
    step_id UUID NOT NULL REFERENCES project_roadmap_steps(id) ON DELETE CASCADE,
    dependency_step_id UUID NOT NULL REFERENCES project_roadmap_steps(id) ON DELETE CASCADE,
    PRIMARY KEY (step_id, dependency_step_id),
    CHECK (step_id <> dependency_step_id)
);
