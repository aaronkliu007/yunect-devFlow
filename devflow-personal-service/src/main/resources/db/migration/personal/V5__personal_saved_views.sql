CREATE TABLE personal_view_heads (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 revision BIGINT NOT NULL,
 UNIQUE KEY ux_view_owner (issuer, subject_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE personal_views (
 owner_id BIGINT NOT NULL,
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 name VARCHAR(80) NOT NULL,
 status_filter VARCHAR(32) NOT NULL,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NULL,
 type_filter VARCHAR(16) NOT NULL,
 priority_filter VARCHAR(16) NOT NULL,
 deadline_filter VARCHAR(16) NOT NULL,
 sort_filter VARCHAR(16) NOT NULL,
 keyword VARCHAR(120) NOT NULL,
 PRIMARY KEY(owner_id,id),
 CONSTRAINT fk_view_owner FOREIGN KEY(owner_id) REFERENCES personal_view_heads(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE personal_view_events (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 owner_id BIGINT NOT NULL,
 expected_revision BIGINT NOT NULL,
 content_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 result_revision BIGINT NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_view_event_owner FOREIGN KEY(owner_id) REFERENCES personal_view_heads(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
