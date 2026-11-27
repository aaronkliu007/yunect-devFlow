CREATE TABLE code_gitlab_bindings (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 tenant_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 repository_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 active_repository CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 gitlab_project_id BIGINT NOT NULL,
 secret_digest BINARY(32) NOT NULL,
 created_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 created_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 created_at DATETIME(6) NOT NULL,
 revoked_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NULL,
 revoked_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NULL,
 revoked_at DATETIME(6) NULL,
 UNIQUE KEY ux_gitlab_active_repo(active_repository),
 INDEX ix_gitlab_scope(tenant_id(80),project_id(80),id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
