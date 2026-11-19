CREATE TABLE requirement_target_heads (
 requirement_id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 revision BIGINT NOT NULL, target_id CHAR(36) NULL, target_revision BIGINT NULL
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_target_events (
 request_id CHAR(36) PRIMARY KEY, requirement_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 expected_requirement_revision BIGINT NOT NULL, old_target_id CHAR(36) NULL, old_target_revision BIGINT NULL,
 target_id CHAR(36) NULL, target_revision BIGINT NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_requirement_target_head FOREIGN KEY(requirement_id) REFERENCES requirement_target_heads(requirement_id),
 UNIQUE KEY ux_requirement_target_revision(requirement_id,revision)
) CHARACTER SET utf8mb4;
