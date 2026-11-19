ALTER TABLE work_items ADD COLUMN original_title VARCHAR(255) NULL;
UPDATE work_items SET original_title=title;
ALTER TABLE work_items MODIFY COLUMN original_title VARCHAR(255) NOT NULL;
CREATE TABLE work_item_plans (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    item_id CHAR(36) NOT NULL,
    priority VARCHAR(16) NOT NULL,
    start_date DATE NULL,
    due_date DATE NULL,
    PRIMARY KEY (tenant_id, project_id, item_id),
    FOREIGN KEY (tenant_id, project_id, item_id) REFERENCES work_items (tenant_id, project_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE work_item_plan_history (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    item_id CHAR(36) NOT NULL,
    version BIGINT NOT NULL,
    old_title VARCHAR(255) NOT NULL, old_priority VARCHAR(16) NOT NULL, old_start DATE NULL, old_due DATE NULL,
    new_title VARCHAR(255) NOT NULL, new_priority VARCHAR(16) NOT NULL, new_start DATE NULL, new_due DATE NULL,
    actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tenant_id, project_id, item_id, version),
    FOREIGN KEY (tenant_id, project_id, item_id) REFERENCES work_items (tenant_id, project_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
