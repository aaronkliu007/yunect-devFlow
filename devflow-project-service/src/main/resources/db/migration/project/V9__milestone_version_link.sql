CREATE TABLE project_milestone_version_links (
 milestone_id CHAR(36) PRIMARY KEY, version_id CHAR(36), revision BIGINT NOT NULL,
 CONSTRAINT fk_mvl_milestone FOREIGN KEY (milestone_id) REFERENCES project_milestones(id),
 CONSTRAINT fk_mvl_version FOREIGN KEY (version_id) REFERENCES project_delivery_versions(id)
) CHARACTER SET utf8mb4;
CREATE TABLE project_milestone_version_events (
 request_id CHAR(36) PRIMARY KEY, milestone_id CHAR(36) NOT NULL, version_id CHAR(36), revision BIGINT NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 UNIQUE KEY ux_mvl_event_revision (milestone_id,revision),
 CONSTRAINT fk_mvle_milestone FOREIGN KEY (milestone_id) REFERENCES project_milestones(id)
) CHARACTER SET utf8mb4;
