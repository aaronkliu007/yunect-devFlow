CREATE TABLE requirement_change_records (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 requirement_id CHAR(36) NOT NULL, requirement_version BIGINT NOT NULL, description VARCHAR(4000) NOT NULL,
 approval_reference VARCHAR(255) NOT NULL, delta_person_days DECIMAL(14,2) NOT NULL,
 status VARCHAR(16) NOT NULL, baseline_posted BOOLEAN NOT NULL,
 creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 confirmer_issuer VARCHAR(255) NULL, confirmer_subject VARCHAR(255) NULL,
 created_at DATETIME(6) NOT NULL, confirmed_at DATETIME(6) NULL,
 INDEX ix_requirement_change (requirement_id, created_at, id)
) CHARACTER SET utf8mb4;
