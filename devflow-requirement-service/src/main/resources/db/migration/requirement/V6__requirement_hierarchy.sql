CREATE TABLE requirement_tree_locks (
 tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 PRIMARY KEY(tenant_id,project_id)
) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
CREATE TABLE requirement_tree_heads (
 requirement_id CHAR(36) PRIMARY KEY, parent_id CHAR(36) NULL, revision BIGINT NOT NULL,
 CONSTRAINT fk_tree_child FOREIGN KEY(requirement_id) REFERENCES requirement_heads(id),
 CONSTRAINT fk_tree_parent FOREIGN KEY(parent_id) REFERENCES requirement_heads(id),
 INDEX ix_tree_parent(parent_id,requirement_id)
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_tree_events (
 request_id CHAR(36) PRIMARY KEY, requirement_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 expected_requirement_revision BIGINT NOT NULL, old_parent_id CHAR(36) NULL, parent_id CHAR(36) NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_tree_event_child FOREIGN KEY(requirement_id) REFERENCES requirement_heads(id),
 UNIQUE KEY uq_tree_event_revision(requirement_id,revision)
) CHARACTER SET utf8mb4;
