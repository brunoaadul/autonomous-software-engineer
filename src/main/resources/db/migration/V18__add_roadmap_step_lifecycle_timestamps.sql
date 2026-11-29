ALTER TABLE project_roadmap_steps
    ADD COLUMN started_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE project_roadmap_steps
    ADD COLUMN completed_at TIMESTAMP WITH TIME ZONE;
