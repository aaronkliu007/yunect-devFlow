CREATE TABLE release_reviews (
 sequence_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 request_id CHAR(36) NOT NULL UNIQUE,
 tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL, version_id CHAR(36) NOT NULL,
 version_revision BIGINT NOT NULL, version_name VARCHAR(255) NOT NULL,
 outcome VARCHAR(16) NOT NULL, rationale TEXT NOT NULL, evidence TEXT NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 INDEX idx_release_review_scope (tenant_id(64),project_id(64),version_id,sequence_id)
) CHARACTER SET utf8mb4;
