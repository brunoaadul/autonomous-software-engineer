CREATE TABLE project_file_changes (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id),
    path VARCHAR(1024) NOT NULL,
    action VARCHAR(10) NOT NULL,
    status VARCHAR(10) NOT NULL,
    previous_content TEXT,
    proposed_content TEXT,
    reason VARCHAR(2000),
    created_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP
);

CREATE INDEX idx_project_file_changes_project_created
    ON project_file_changes(project_id, created_at DESC);
