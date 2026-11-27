CREATE TABLE project_task_status_events (
    id UUID PRIMARY KEY,
    task_id UUID NOT NULL REFERENCES project_tasks (id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status VARCHAR(20) NOT NULL,
    reason VARCHAR(2000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_project_task_status_events_task_created_at
    ON project_task_status_events (task_id, created_at ASC);
