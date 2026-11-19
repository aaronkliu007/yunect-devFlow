CREATE TABLE work_item_comments (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    item_id CHAR(36) NOT NULL,
    id CHAR(36) NOT NULL,
    body MEDIUMTEXT NOT NULL,
    actor_issuer VARCHAR(255) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tenant_id, project_id, item_id, id),
    INDEX idx_comments_recent (tenant_id, project_id, item_id, created_at, id),
    FOREIGN KEY (tenant_id, project_id, item_id) REFERENCES work_items (tenant_id, project_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
