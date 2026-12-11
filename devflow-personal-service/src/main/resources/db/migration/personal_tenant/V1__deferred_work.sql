CREATE TABLE personal_deferred_owners (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 UNIQUE KEY ux_deferred_owner (issuer, subject_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE personal_deferred_events (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 owner_id BIGINT NOT NULL,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 deferred BOOLEAN NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_deferred_event_owner FOREIGN KEY(owner_id) REFERENCES personal_deferred_owners(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE personal_deferred_work (
 owner_id BIGINT NOT NULL,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 created_at DATETIME(6) NOT NULL,
 PRIMARY KEY(owner_id, tenant_id, project_id, item_id),
 CONSTRAINT fk_deferred_owner FOREIGN KEY(owner_id) REFERENCES personal_deferred_owners(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
