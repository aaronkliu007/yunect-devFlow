CREATE TABLE design_artifact_heads (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 requirement_id CHAR(36) NOT NULL, current_version BIGINT NOT NULL, creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 INDEX ix_design_scope(tenant_id(100),project_id(100),requirement_id,id)
) CHARACTER SET utf8mb4;
CREATE TABLE design_artifact_versions (
 artifact_id CHAR(36) NOT NULL, version BIGINT NOT NULL, requirement_version BIGINT NOT NULL,
 title VARCHAR(255) NOT NULL, url VARCHAR(2048) NOT NULL, notes MEDIUMTEXT NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 PRIMARY KEY(artifact_id,version),CONSTRAINT fk_design_version_head FOREIGN KEY(artifact_id) REFERENCES design_artifact_heads(id)
) CHARACTER SET utf8mb4;
