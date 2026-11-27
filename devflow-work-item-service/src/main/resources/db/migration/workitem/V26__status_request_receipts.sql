CREATE TABLE work_item_status_requests (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 expected_version BIGINT NOT NULL,
 target_status VARCHAR(32) NOT NULL,
 reason VARCHAR(1000),
 result_title VARCHAR(255) NOT NULL,
 result_version BIGINT NOT NULL,
 result_assignee_issuer VARCHAR(255),
 result_assignee_subject VARCHAR(255),
 result_type VARCHAR(32) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 FOREIGN KEY (tenant_id,project_id,item_id,result_version) REFERENCES work_item_history (tenant_id,project_id,item_id,version)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
