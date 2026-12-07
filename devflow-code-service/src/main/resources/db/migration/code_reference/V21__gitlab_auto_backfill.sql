CREATE TABLE code_gitlab_auto_backfill (
 event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 state VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 attempts INT NOT NULL DEFAULT 0,
 lease_token CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 lease_until DATETIME(6) NULL,
 retry_after DATETIME(6) NULL,
 processed_at DATETIME(6) NULL,
 CONSTRAINT fk_gitlab_auto_backfill_event FOREIGN KEY (event_id) REFERENCES code_gitlab_push_events(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
