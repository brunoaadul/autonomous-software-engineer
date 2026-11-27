ALTER TABLE project_tasks
    ADD COLUMN review_reason VARCHAR(2000);

ALTER TABLE project_tasks
    ADD COLUMN reviewed_at TIMESTAMP WITH TIME ZONE;
