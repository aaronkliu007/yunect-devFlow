CREATE TABLE project_hierarchy_locks (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL PRIMARY KEY
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE project_hierarchy (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 parent_id VARCHAR(128) COLLATE utf8mb4_0900_bin NULL,
 revision BIGINT NOT NULL,
 PRIMARY KEY (tenant_id,project_id), INDEX project_hierarchy_parent (tenant_id,parent_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE project_hierarchy_changes (
 tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 previous_parent_id VARCHAR(128) COLLATE utf8mb4_0900_bin NULL,
 parent_id VARCHAR(128) COLLATE utf8mb4_0900_bin NULL,
 expected_revision BIGINT NOT NULL,
 resulting_revision BIGINT NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 changed_at DATETIME(6) NOT NULL,
 PRIMARY KEY (tenant_id,request_id), INDEX project_hierarchy_history (tenant_id,project_id,resulting_revision)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
