CREATE TABLE project_test_runs (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    task_id UUID NOT NULL REFERENCES project_tasks(id) ON DELETE CASCADE,
    framework VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    exit_code INTEGER,
    test_count INTEGER,
    failure_count INTEGER,
    error_count INTEGER,
    skipped_count INTEGER,
    output TEXT,
    working_directory VARCHAR(1024) NOT NULL,
    timeout_seconds INTEGER NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_project_test_runs_task_started
    ON project_test_runs(project_id, task_id, started_at DESC);
