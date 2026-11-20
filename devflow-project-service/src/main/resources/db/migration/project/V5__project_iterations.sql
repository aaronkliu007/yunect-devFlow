CREATE TABLE project_iterations (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 scope_key CHAR(64) NOT NULL, name_key CHAR(64) NOT NULL, name VARCHAR(255) NOT NULL,
 start_date DATE NOT NULL, end_date DATE NOT NULL, status VARCHAR(16) NOT NULL, revision BIGINT NOT NULL,
 creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 UNIQUE KEY ux_project_iteration_name(scope_key,name_key), INDEX ix_project_iteration_scope(tenant_id(100),project_id(100),id)
) CHARACTER SET utf8mb4;
CREATE TABLE project_iteration_events (
 request_id CHAR(36) PRIMARY KEY, iteration_id CHAR(36) NOT NULL, revision BIGINT NOT NULL, action_type VARCHAR(16) NOT NULL,
 name VARCHAR(255) NOT NULL, start_date DATE NOT NULL, end_date DATE NOT NULL, status VARCHAR(16) NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_iteration_event FOREIGN KEY(iteration_id) REFERENCES project_iterations(id),
 UNIQUE KEY ux_iteration_event_revision(iteration_id,revision)
) CHARACTER SET utf8mb4;
