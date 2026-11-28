ALTER TABLE project_tasks
    ADD COLUMN acceptance_criteria VARCHAR(10000);

ALTER TABLE project_tasks
    ADD COLUMN assumptions VARCHAR(5000);

ALTER TABLE project_tasks
    ADD COLUMN conflicts VARCHAR(5000);
