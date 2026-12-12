CREATE TABLE work_item_custom_options (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 field_id CHAR(36) NOT NULL, position INT NOT NULL,
 label VARCHAR(80) COLLATE utf8mb4_0900_bin NOT NULL,
 PRIMARY KEY (tenant_id,project_id,field_id,position),
 FOREIGN KEY (tenant_id,project_id,field_id) REFERENCES work_item_custom_fields(tenant_id,project_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE work_item_custom_option_changes (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 field_id CHAR(36) NOT NULL, revision BIGINT NOT NULL, position INT NOT NULL,
 label VARCHAR(80) COLLATE utf8mb4_0900_bin NOT NULL,
 PRIMARY KEY (tenant_id,project_id,field_id,revision,position),
 FOREIGN KEY (tenant_id,project_id,field_id,revision) REFERENCES work_item_custom_field_changes(tenant_id,project_id,field_id,revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
