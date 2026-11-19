CREATE TABLE attachment_reservations (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 requirement_id CHAR(36) NOT NULL, requirement_version BIGINT NOT NULL,
 original_filename VARCHAR(255) NOT NULL, content_type VARCHAR(255) NOT NULL, content_length BIGINT NOT NULL,
 sha256 CHAR(64) NOT NULL, creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 status VARCHAR(16) NOT NULL, created_at DATETIME(6) NOT NULL,
 INDEX ix_attachment_pending(status,created_at,id), INDEX ix_attachment_requirement(tenant_id(100),project_id(100),requirement_id,id)
) CHARACTER SET utf8mb4;
