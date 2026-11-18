CREATE TABLE project_catalog (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    name VARCHAR(160) NOT NULL,
    creator_issuer VARCHAR(255) NOT NULL,
    creator_subject VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tenant_id, project_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;

CREATE TABLE project_permission_history (
    event_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    actor_issuer VARCHAR(255) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    target_issuer VARCHAR(255) NOT NULL,
    target_subject VARCHAR(255) NOT NULL,
    previous_permissions VARCHAR(512) NOT NULL,
    permissions VARCHAR(512) NOT NULL,
    revision BIGINT NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    INDEX idx_project_permission_history (tenant_id, project_id, event_id),
    FOREIGN KEY (tenant_id, project_id) REFERENCES project_catalog (tenant_id, project_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;

CREATE TABLE project_member_versions (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    revision BIGINT NOT NULL,
    PRIMARY KEY (tenant_id, project_id, issuer, subject_id),
    FOREIGN KEY (tenant_id, project_id) REFERENCES project_catalog (tenant_id, project_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
