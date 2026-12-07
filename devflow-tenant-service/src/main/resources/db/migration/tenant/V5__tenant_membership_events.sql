CREATE TABLE tenant_membership_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    action VARCHAR(32) NOT NULL,
    actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    KEY idx_tenant_member_events (tenant_id, issuer, subject_id, id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
