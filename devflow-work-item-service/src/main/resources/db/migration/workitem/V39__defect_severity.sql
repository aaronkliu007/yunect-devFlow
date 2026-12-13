CREATE TABLE work_item_severity (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL,
 severity VARCHAR(16) NULL,
 revision BIGINT NOT NULL,
 PRIMARY KEY (tenant_id,project_id,item_id),
 FOREIGN KEY (tenant_id,project_id,item_id) REFERENCES work_items (tenant_id,project_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE work_item_severity_history (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL,
 revision BIGINT NOT NULL,
 previous_severity VARCHAR(16) NULL,
 current_severity VARCHAR(16) NULL,
 request_id CHAR(36) NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 occurred_at DATETIME(6) NOT NULL,
 PRIMARY KEY (tenant_id,project_id,item_id,revision),
 UNIQUE KEY (request_id),
 FOREIGN KEY (tenant_id,project_id,item_id) REFERENCES work_items (tenant_id,project_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
