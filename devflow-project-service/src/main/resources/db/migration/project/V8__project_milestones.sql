CREATE TABLE project_milestones (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 name VARCHAR(255) NOT NULL, planned_date DATE NOT NULL, status VARCHAR(16) NOT NULL,
 revision BIGINT NOT NULL, creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 INDEX ix_project_milestone_scope(tenant_id(100), project_id(100), planned_date, id)
) CHARACTER SET utf8mb4;
CREATE TABLE project_milestone_events (
 request_id CHAR(36) PRIMARY KEY, milestone_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 name VARCHAR(255) NOT NULL, planned_date DATE NOT NULL, status VARCHAR(16) NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_milestone_event FOREIGN KEY(milestone_id) REFERENCES project_milestones(id),
 UNIQUE KEY ux_milestone_event_revision(milestone_id,revision)
) CHARACTER SET utf8mb4;
