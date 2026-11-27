CREATE TABLE work_item_unknown_status_repairs (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL,
 expected_version BIGINT NOT NULL,
 old_status VARCHAR(32) NOT NULL,
 new_status VARCHAR(32) NOT NULL,
 reason VARCHAR(1000) NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 result_version BIGINT NOT NULL,
 created_at DATETIME(6) NOT NULL,
 INDEX idx_unknown_repair_item (tenant_id,project_id,item_id,result_version),
 FOREIGN KEY (tenant_id,project_id,item_id) REFERENCES work_items (tenant_id,project_id,id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
