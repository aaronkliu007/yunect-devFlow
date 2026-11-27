CREATE TABLE work_item_dependency_locks (
  tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
  project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
  PRIMARY KEY (tenant_id, project_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;

CREATE TABLE work_item_dependencies (
  tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
  project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
  item_id CHAR(36) NOT NULL,
  prerequisite_id CHAR(36) NOT NULL,
  PRIMARY KEY (tenant_id, project_id, item_id, prerequisite_id),
  INDEX idx_dependency_reverse (tenant_id, project_id, prerequisite_id, item_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;

CREATE TABLE work_item_dependency_events (
  request_id CHAR(36) NOT NULL,
  tenant_id VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
  project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
  item_id CHAR(36) NOT NULL,
  prerequisite_id CHAR(36) NOT NULL,
  added BOOLEAN NOT NULL,
  actor_issuer VARCHAR(255) NOT NULL,
  actor_subject VARCHAR(255) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY (request_id),
  INDEX idx_dependency_events_item (tenant_id, project_id, item_id, created_at, request_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
