CREATE TABLE work_item_acknowledgements (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL,
 assignment_version BIGINT NOT NULL,
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 acknowledged_at DATETIME(6) NOT NULL,
 PRIMARY KEY (tenant_id,project_id,item_id,assignment_version),
 UNIQUE KEY ux_ack_request (request_id),
 FOREIGN KEY (tenant_id,project_id,item_id,assignment_version) REFERENCES work_item_assignment_history (tenant_id,project_id,item_id,version)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
