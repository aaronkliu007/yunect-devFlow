CREATE TABLE work_item_custom_field_heads (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 PRIMARY KEY (tenant_id,project_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE work_item_custom_fields (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 id CHAR(36) NOT NULL, name VARCHAR(80) NOT NULL, field_type VARCHAR(16) NOT NULL,
 enabled BOOLEAN NOT NULL, revision BIGINT NOT NULL,
 creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 PRIMARY KEY (tenant_id,project_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE work_item_custom_values (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL, field_id CHAR(36) NOT NULL,
 value TEXT NULL, revision BIGINT NOT NULL,
 PRIMARY KEY (tenant_id,project_id,item_id,field_id),
 FOREIGN KEY (tenant_id,project_id,item_id) REFERENCES work_items(tenant_id,project_id,id),
 FOREIGN KEY (tenant_id,project_id,field_id) REFERENCES work_item_custom_fields(tenant_id,project_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE work_item_custom_events (
 request_id CHAR(36) NOT NULL PRIMARY KEY,
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) NOT NULL, field_id CHAR(36) NOT NULL,
 expected_revision BIGINT NOT NULL, field_revision BIGINT NOT NULL,
 old_value TEXT NULL, new_value TEXT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, occurred_at DATETIME(6) NOT NULL,
 INDEX idx_custom_events_item (tenant_id,project_id,item_id,field_id,occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE work_item_custom_field_changes (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 field_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 name VARCHAR(80) NOT NULL, enabled BOOLEAN NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, occurred_at DATETIME(6) NOT NULL,
 PRIMARY KEY (tenant_id,project_id,field_id,revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
