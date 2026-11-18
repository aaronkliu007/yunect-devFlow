CREATE TABLE ai_runs (
    id CHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(255) NOT NULL,
    project_id VARCHAR(255) NOT NULL,
    skill_id VARCHAR(255) NOT NULL,
    subject_issuer VARCHAR(255) NOT NULL,
    subject_id VARCHAR(255) NOT NULL,
    subject_active BOOLEAN NOT NULL,
    created_at VARCHAR(40) NOT NULL,
    status VARCHAR(32) NOT NULL
) CHARACTER SET utf8mb4;

CREATE TABLE ai_run_sources (
    run_id CHAR(36) NOT NULL,
    position INT NOT NULL,
    source_type VARCHAR(255) NOT NULL,
    source_id VARCHAR(255) NOT NULL,
    source_version VARCHAR(255) NOT NULL,
    PRIMARY KEY (run_id, position),
    CONSTRAINT fk_ai_source_run FOREIGN KEY (run_id) REFERENCES ai_runs(id)
) CHARACTER SET utf8mb4;
