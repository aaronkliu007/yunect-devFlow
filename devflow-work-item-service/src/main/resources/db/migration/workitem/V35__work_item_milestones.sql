CREATE TABLE work_item_milestone_heads (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL, project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL, item_id CHAR(36) NOT NULL,
 revision BIGINT NOT NULL, target_id CHAR(36) NULL, target_revision BIGINT NULL, target_name VARCHAR(255) NULL,
 PRIMARY KEY(tenant_id,project_id,item_id)
) CHARACTER SET utf8mb4;
CREATE TABLE work_item_milestone_events (
 request_id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL, project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL, item_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 expected_item_revision BIGINT NOT NULL, old_target_id CHAR(36) NULL, old_target_revision BIGINT NULL, old_target_name VARCHAR(255) NULL,
 target_id CHAR(36) NULL, target_revision BIGINT NULL, target_name VARCHAR(255) NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_work_item_milestone_head FOREIGN KEY(tenant_id,project_id,item_id) REFERENCES work_item_milestone_heads(tenant_id,project_id,item_id),
 UNIQUE KEY ux_work_item_milestone_revision(tenant_id,project_id,item_id,revision)
) CHARACTER SET utf8mb4;

CREATE INDEX idx_work_item_milestone_lookup ON work_item_milestone_heads (tenant_id,project_id,target_id,item_id);
