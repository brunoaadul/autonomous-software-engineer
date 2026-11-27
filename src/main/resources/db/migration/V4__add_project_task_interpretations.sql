ALTER TABLE project_tasks
    ADD COLUMN interpretation VARCHAR(10000);

ALTER TABLE project_tasks
    ADD COLUMN clarifications VARCHAR(10000);

ALTER TABLE project_tasks
    ADD COLUMN implementation_plan VARCHAR(10000);
