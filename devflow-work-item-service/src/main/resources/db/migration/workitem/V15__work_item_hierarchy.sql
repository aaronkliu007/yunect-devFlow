CREATE TABLE work_item_tree_locks (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL, project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 PRIMARY KEY(tenant_id,project_id)
) CHARACTER SET utf8mb4;
CREATE TABLE work_item_tree_heads (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL, project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL, parent_id CHAR(36) NULL, revision BIGINT NOT NULL,
 PRIMARY KEY(tenant_id,project_id,item_id), INDEX ix_work_item_tree_parent(tenant_id,project_id,parent_id,item_id),
 FOREIGN KEY(tenant_id,project_id,item_id) REFERENCES work_items(tenant_id,project_id,id),
 FOREIGN KEY(tenant_id,project_id,parent_id) REFERENCES work_items(tenant_id,project_id,id)
) CHARACTER SET utf8mb4;
CREATE TABLE work_item_tree_events (
 request_id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL, item_id CHAR(36) NOT NULL,
 revision BIGINT NOT NULL, expected_item_revision BIGINT NOT NULL,
 old_parent_id CHAR(36) NULL, old_parent_title VARCHAR(255) NULL, parent_id CHAR(36) NULL, parent_title VARCHAR(255) NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 FOREIGN KEY(tenant_id,project_id,item_id) REFERENCES work_item_tree_heads(tenant_id,project_id,item_id),
 UNIQUE KEY uq_work_item_tree_revision(tenant_id,project_id,item_id,revision)
) CHARACTER SET utf8mb4;
