CREATE TABLE requirement_milestone_heads (
 requirement_id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 revision BIGINT NOT NULL, target_id CHAR(36) NULL, target_revision BIGINT NULL
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_milestone_events (
 request_id CHAR(36) PRIMARY KEY, requirement_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 expected_requirement_revision BIGINT NOT NULL, old_target_id CHAR(36) NULL, old_target_revision BIGINT NULL,
 target_id CHAR(36) NULL, target_revision BIGINT NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_requirement_milestone_head FOREIGN KEY(requirement_id) REFERENCES requirement_milestone_heads(requirement_id),
 UNIQUE KEY ux_requirement_milestone_revision(requirement_id,revision)
) CHARACTER SET utf8mb4;

ALTER TABLE requirement_milestone_heads ADD COLUMN target_name VARCHAR(255) NULL;
ALTER TABLE requirement_milestone_events ADD COLUMN old_target_name VARCHAR(255) NULL, ADD COLUMN target_name VARCHAR(255) NULL;

CREATE INDEX idx_requirement_milestone_lookup ON requirement_milestone_heads (target_id, tenant_id(100), project_id(100), requirement_id);
