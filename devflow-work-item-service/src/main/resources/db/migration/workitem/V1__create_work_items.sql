CREATE TABLE work_items (
    id CHAR(36) NOT NULL,
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    title VARCHAR(255) NOT NULL,
    creator_issuer VARCHAR(255) NOT NULL,
    creator_subject VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tenant_id, project_id, id),
    INDEX idx_work_items_project (tenant_id, project_id, created_at)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
