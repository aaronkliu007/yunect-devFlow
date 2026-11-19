CREATE TABLE work_item_details (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    item_id CHAR(36) NOT NULL,
    description MEDIUMTEXT NOT NULL,
    reproduction MEDIUMTEXT NOT NULL,
    expected_result MEDIUMTEXT NOT NULL,
    actual_result MEDIUMTEXT NOT NULL,
    PRIMARY KEY (tenant_id, project_id, item_id),
    FOREIGN KEY (tenant_id, project_id, item_id) REFERENCES work_items (tenant_id, project_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE work_item_detail_history (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    item_id CHAR(36) NOT NULL,
    version BIGINT NOT NULL,
    old_description MEDIUMTEXT NOT NULL, old_reproduction MEDIUMTEXT NOT NULL, old_expected MEDIUMTEXT NOT NULL, old_actual MEDIUMTEXT NOT NULL,
    new_description MEDIUMTEXT NOT NULL, new_reproduction MEDIUMTEXT NOT NULL, new_expected MEDIUMTEXT NOT NULL, new_actual MEDIUMTEXT NOT NULL,
    actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tenant_id, project_id, item_id, version),
    FOREIGN KEY (tenant_id, project_id, item_id) REFERENCES work_items (tenant_id, project_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
