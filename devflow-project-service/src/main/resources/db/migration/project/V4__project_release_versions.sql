CREATE TABLE project_delivery_versions (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 scope_key CHAR(64) NOT NULL, name_key CHAR(64) NOT NULL, name VARCHAR(255) NOT NULL,
 planned_date DATE NULL, status VARCHAR(16) NOT NULL, revision BIGINT NOT NULL,
 creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 UNIQUE KEY ux_project_version_name(scope_key,name_key), INDEX ix_project_version_scope(tenant_id(100),project_id(100),id)
) CHARACTER SET utf8mb4;
CREATE TABLE project_delivery_version_events (
 request_id CHAR(36) PRIMARY KEY, version_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 action_type VARCHAR(16) NOT NULL, name VARCHAR(255) NOT NULL, planned_date DATE NULL, status VARCHAR(16) NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_project_delivery_version_event FOREIGN KEY (version_id) REFERENCES project_delivery_versions(id),
 UNIQUE KEY ux_project_version_event_revision(version_id,revision)
) CHARACTER SET utf8mb4;
