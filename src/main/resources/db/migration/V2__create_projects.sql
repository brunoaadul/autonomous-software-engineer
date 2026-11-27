CREATE TABLE projects (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(5000) NOT NULL,
    objective VARCHAR(2000) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_projects_account_created_at ON projects (account_id, created_at DESC);
