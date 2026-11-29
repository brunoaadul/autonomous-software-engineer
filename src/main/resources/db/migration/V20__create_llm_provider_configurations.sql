CREATE TABLE llm_provider_configurations (
    provider VARCHAR(40) PRIMARY KEY,
    base_url VARCHAR(2000) NOT NULL,
    model VARCHAR(200) NOT NULL,
    api_version VARCHAR(100),
    encrypted_api_key VARCHAR(8192),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX idx_llm_provider_one_active
    ON llm_provider_configurations (active)
    WHERE active = TRUE;
