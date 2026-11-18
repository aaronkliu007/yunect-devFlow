ALTER TABLE work_items ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'TODO', ADD COLUMN version BIGINT NOT NULL DEFAULT 1;
CREATE TABLE work_item_history (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    item_id CHAR(36) NOT NULL,
    version BIGINT NOT NULL,
    old_status VARCHAR(32) NOT NULL,
    new_status VARCHAR(32) NOT NULL,
    actor_issuer VARCHAR(255) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tenant_id, project_id, item_id, version),
    FOREIGN KEY (tenant_id, project_id, item_id) REFERENCES work_items (tenant_id, project_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
