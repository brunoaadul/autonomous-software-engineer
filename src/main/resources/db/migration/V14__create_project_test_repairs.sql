CREATE TABLE project_test_repairs (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    task_id UUID NOT NULL REFERENCES project_tasks(id) ON DELETE CASCADE,
    failed_test_run_id UUID NOT NULL REFERENCES project_test_runs(id) ON DELETE CASCADE,
    status VARCHAR(30) NOT NULL,
    failure_signature VARCHAR(64) NOT NULL,
    fix_signature VARCHAR(64),
    diagnosis TEXT,
    fix_summary VARCHAR(2000),
    changed_files TEXT,
    verification_exit_code INTEGER,
    verification_output TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_project_test_repairs_run_created
    ON project_test_repairs(project_id, task_id, failed_test_run_id, created_at DESC);

CREATE INDEX idx_project_test_repairs_failure_signature
    ON project_test_repairs(project_id, failure_signature, status);
