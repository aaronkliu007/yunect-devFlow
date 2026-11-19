CREATE TABLE work_item_child_creations (
 request_id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL, parent_id CHAR(36) NOT NULL,
 expected_parent_revision BIGINT NOT NULL, child_id CHAR(36) NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 UNIQUE KEY uq_work_item_child(tenant_id,project_id,child_id),
 FOREIGN KEY(tenant_id,project_id,parent_id) REFERENCES work_items(tenant_id,project_id,id),
 FOREIGN KEY(tenant_id,project_id,child_id) REFERENCES work_items(tenant_id,project_id,id)
) CHARACTER SET utf8mb4;
