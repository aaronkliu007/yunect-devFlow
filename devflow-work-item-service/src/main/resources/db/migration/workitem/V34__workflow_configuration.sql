CREATE TABLE work_item_workflow_heads (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_type VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision BIGINT NOT NULL,
 PRIMARY KEY (tenant_id,project_id,item_type)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE work_item_workflow_edges (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_type VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 source_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 target_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 PRIMARY KEY (tenant_id,project_id,item_type,source_status,target_status)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE work_item_workflow_events (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_type VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 expected_revision BIGINT NOT NULL,
 result_revision BIGINT NOT NULL,
 previous_edges TEXT NOT NULL,
 current_edges TEXT NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 occurred_at DATETIME(6) NOT NULL,
 INDEX idx_workflow_history (tenant_id,project_id,item_type,result_revision)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
