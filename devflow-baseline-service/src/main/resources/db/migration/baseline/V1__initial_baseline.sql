CREATE TABLE project_baselines (
 id CHAR(36) NOT NULL PRIMARY KEY, scope_key CHAR(64) NOT NULL UNIQUE,
 tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 initial_person_days DECIMAL(14,2) NOT NULL, approval_reference VARCHAR(255) NOT NULL,
 note TEXT NOT NULL, creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL
) CHARACTER SET utf8mb4;
