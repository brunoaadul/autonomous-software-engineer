CREATE TABLE project_command_executions (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    task_id UUID REFERENCES project_tasks(id) ON DELETE SET NULL,
    executable VARCHAR(64) NOT NULL,
    arguments_json VARCHAR(10000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    exit_code INTEGER,
    stdout TEXT,
    stderr TEXT,
    timeout_seconds INTEGER NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_project_command_executions_task_started
    ON project_command_executions(task_id, started_at DESC);
