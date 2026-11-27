CREATE TABLE code_project_repositories (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 tenant_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 name VARCHAR(255) NOT NULL,
 url VARCHAR(2048) NOT NULL,
 active_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 creator_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 creator_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 created_at DATETIME(6) NOT NULL,
 archive_request CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 archive_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NULL,
 archive_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NULL,
 archived_at DATETIME(6) NULL,
 UNIQUE KEY ux_repo_active(active_key), UNIQUE KEY ux_repo_archive(archive_request),
 INDEX ix_repo_scope(tenant_id(80),project_id(80),id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
