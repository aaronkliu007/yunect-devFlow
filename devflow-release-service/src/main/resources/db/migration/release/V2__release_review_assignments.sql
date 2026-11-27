CREATE TABLE release_review_assignments (
 sequence_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, id CHAR(36) NOT NULL UNIQUE,
 slot_key CHAR(64) NULL UNIQUE, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 version_id CHAR(36) NOT NULL, version_revision BIGINT NOT NULL, version_name VARCHAR(255) NOT NULL,
 requester_issuer VARCHAR(255) NOT NULL, requester_subject VARCHAR(255) NOT NULL,
 reviewer_issuer VARCHAR(255) NOT NULL, reviewer_subject VARCHAR(255) NOT NULL,
 state VARCHAR(16) NOT NULL, outcome VARCHAR(16) NULL, rationale TEXT NULL,
 resolution_id CHAR(36) NULL UNIQUE, resolver_issuer VARCHAR(255) NULL, resolver_subject VARCHAR(255) NULL,
 created_at DATETIME(6) NOT NULL, resolved_at DATETIME(6) NULL,
 INDEX idx_release_assignments_project (tenant_id(64),project_id(64),version_id,sequence_id),
 INDEX idx_release_assignments_reviewer (tenant_id(64),project_id(64),reviewer_issuer(48),reviewer_subject(48),state,sequence_id)
) CHARACTER SET utf8mb4;
