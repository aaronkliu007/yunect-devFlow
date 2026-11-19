CREATE TABLE requirement_lifecycle_heads (
 requirement_id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 revision BIGINT NOT NULL, status VARCHAR(32) NOT NULL, accepted_requirement_version BIGINT NULL,
 CONSTRAINT fk_lifecycle_requirement FOREIGN KEY(requirement_id) REFERENCES requirement_heads(id)
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_lifecycle_events (
 request_id CHAR(36) PRIMARY KEY, requirement_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 expected_requirement_version BIGINT NOT NULL, from_status VARCHAR(32) NOT NULL, to_status VARCHAR(32) NOT NULL,
 accepted_requirement_version BIGINT NULL, note TEXT NOT NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL, CONSTRAINT fk_lifecycle_head FOREIGN KEY(requirement_id) REFERENCES requirement_lifecycle_heads(requirement_id),
 UNIQUE KEY ux_requirement_lifecycle_revision(requirement_id,revision)
) CHARACTER SET utf8mb4;
