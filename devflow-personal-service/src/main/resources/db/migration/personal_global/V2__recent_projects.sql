CREATE TABLE personal_recent_owners (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 UNIQUE KEY ux_recent_owner (issuer, subject_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE personal_recent_projects (
 owner_id BIGINT NOT NULL,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 visited_at DATETIME(6) NOT NULL,
 PRIMARY KEY(owner_id, tenant_id, project_id),
 KEY idx_recent_order(owner_id, visited_at),
 CONSTRAINT fk_recent_owner FOREIGN KEY(owner_id) REFERENCES personal_recent_owners(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
