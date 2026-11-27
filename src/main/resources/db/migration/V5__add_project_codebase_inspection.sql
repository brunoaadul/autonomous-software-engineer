ALTER TABLE projects
    ADD COLUMN repository_url VARCHAR(2048);

ALTER TABLE projects
    ADD COLUMN repository_revision VARCHAR(100);

ALTER TABLE projects
    ADD COLUMN codebase_summary VARCHAR(10000);

ALTER TABLE projects
    ADD COLUMN codebase_inspected_at TIMESTAMP WITH TIME ZONE;
