CREATE TABLE work_item_returns (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL,
 version BIGINT NOT NULL,
 expected_version BIGINT NOT NULL,
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 recipient_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 recipient_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 reason VARCHAR(1000) NOT NULL,
 returned_at DATETIME(6) NOT NULL,
 PRIMARY KEY (tenant_id,project_id,item_id,version),
 UNIQUE KEY ux_return_request (request_id),
 FOREIGN KEY (tenant_id,project_id,item_id,version) REFERENCES work_item_assignment_history (tenant_id,project_id,item_id,version)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
