ALTER TABLE work_items ADD COLUMN assignee_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NULL,
    ADD COLUMN assignee_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NULL;
CREATE TABLE work_item_assignment_history (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    item_id CHAR(36) NOT NULL,
    version BIGINT NOT NULL,
    old_issuer VARCHAR(255) NULL,
    old_subject VARCHAR(255) NULL,
    new_issuer VARCHAR(255) NULL,
    new_subject VARCHAR(255) NULL,
    actor_issuer VARCHAR(255) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tenant_id, project_id, item_id, version),
    FOREIGN KEY (tenant_id, project_id, item_id) REFERENCES work_items (tenant_id, project_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
