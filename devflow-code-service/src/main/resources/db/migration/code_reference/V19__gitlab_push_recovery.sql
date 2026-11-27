CREATE TABLE code_gitlab_push_recoveries (
 event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 recovered_commits INT NOT NULL,
 candidate_overflow BOOLEAN NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL,
 recovered_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_gitlab_recovery_event FOREIGN KEY(event_id) REFERENCES code_gitlab_push_events(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
