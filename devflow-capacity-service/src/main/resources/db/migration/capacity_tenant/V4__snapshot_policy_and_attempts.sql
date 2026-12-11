CREATE TABLE capacity_snapshot_policies (
 scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 enabled BOOLEAN NOT NULL,
 revision BIGINT NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 changed_at DATETIME(6) NOT NULL,
 KEY idx_capacity_policy_enabled(enabled,scope_key)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE capacity_snapshot_policy_history (
 scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision BIGINT NOT NULL,
 enabled BOOLEAN NOT NULL,
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 changed_at DATETIME(6) NOT NULL,
 PRIMARY KEY(scope_key,revision),
 CONSTRAINT fk_capacity_snapshot_policy FOREIGN KEY(scope_key) REFERENCES capacity_snapshot_policies(scope_key)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE capacity_snapshot_attempts (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 work_date DATE NOT NULL,
 attempted_at DATETIME(6) NOT NULL,
 outcome VARCHAR(20) CHARACTER SET ascii NOT NULL,
 reason_code VARCHAR(32) CHARACTER SET ascii NULL,
 snapshot_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 KEY idx_capacity_attempt_project_date(tenant_id,project_id,work_date,attempted_at)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
