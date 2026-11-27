CREATE TABLE code_business_object_links (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 tenant_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 object_type VARCHAR(8) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 object_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 commit_url VARCHAR(2048) NOT NULL,
 repository_url VARCHAR(2048) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 UNIQUE KEY uq_business_commit (event_id,revision,object_type,object_id),
 INDEX ix_business_object (tenant_id,project_id,object_type,object_id),
 CONSTRAINT fk_business_link_event FOREIGN KEY(event_id) REFERENCES code_gitlab_push_events(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
