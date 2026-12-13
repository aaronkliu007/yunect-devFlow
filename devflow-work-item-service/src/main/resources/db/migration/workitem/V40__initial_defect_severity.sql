CREATE TABLE work_item_initial_severities (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL,
 severity VARCHAR(16) NOT NULL,
 PRIMARY KEY (tenant_id,project_id,item_id),
 FOREIGN KEY (tenant_id,project_id,item_id) REFERENCES work_items (tenant_id,project_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
