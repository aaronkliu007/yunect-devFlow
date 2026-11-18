CREATE TABLE project_invitations (
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    id CHAR(36) NOT NULL,
    target_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    target_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    home_tenant VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    permissions VARCHAR(512) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    status VARCHAR(16) NOT NULL,
    creator_issuer VARCHAR(255) NOT NULL,
    creator_subject VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (tenant_id, project_id, id),
    INDEX idx_project_invitee (target_issuer, target_subject, home_tenant, status, expires_at),
    FOREIGN KEY (tenant_id, project_id) REFERENCES project_catalog (tenant_id, project_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;

CREATE TABLE project_invitation_history (
    event_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
    project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
    invitation_id CHAR(36) NOT NULL,
    event_type VARCHAR(16) NOT NULL,
    actor_issuer VARCHAR(255) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    INDEX idx_invitation_events (tenant_id, project_id, invitation_id, event_id),
    FOREIGN KEY (tenant_id, project_id, invitation_id) REFERENCES project_invitations (tenant_id, project_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
