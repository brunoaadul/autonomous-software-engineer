CREATE TABLE project_execution_events (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    task_id UUID REFERENCES project_tasks(id) ON DELETE CASCADE,
    event_type VARCHAR(40) NOT NULL,
    status VARCHAR(30) NOT NULL,
    summary VARCHAR(8000) NOT NULL,
    related_entity_type VARCHAR(40),
    related_entity_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_project_execution_events_task_created
    ON project_execution_events(project_id, task_id, created_at DESC);
