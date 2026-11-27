CREATE TABLE code_gitlab_push_events (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 binding_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 event_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 fingerprint BINARY(32) NOT NULL,
 git_ref VARCHAR(512) COLLATE utf8mb4_0900_bin NOT NULL,
 total_commits INT NOT NULL,
 included_commits INT NOT NULL,
 incomplete BOOLEAN NOT NULL,
 received_at DATETIME(6) NOT NULL,
 UNIQUE KEY ux_gitlab_event(binding_id,event_key)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE code_gitlab_push_commits (
 event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 ordinal INT NOT NULL,
 revision VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 commit_url VARCHAR(2048) NOT NULL,
 message TEXT NOT NULL,
 PRIMARY KEY(event_id,ordinal), UNIQUE KEY ux_gitlab_event_revision(event_id,revision),
 CONSTRAINT fk_gitlab_push_commit_event FOREIGN KEY(event_id) REFERENCES code_gitlab_push_events(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
