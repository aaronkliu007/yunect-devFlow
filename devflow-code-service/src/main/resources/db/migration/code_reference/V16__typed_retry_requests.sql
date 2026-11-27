CREATE TABLE code_gitlab_typed_retry_requests (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 object_type VARCHAR(8) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 object_number BIGINT NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL,
 previous_state VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 previous_reason VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NULL,
 requested_at DATETIME(6) NOT NULL,
 INDEX ix_gitlab_typed_retry_event(event_id,revision,object_type,object_number),
 CONSTRAINT fk_gitlab_typed_retry_event FOREIGN KEY(event_id) REFERENCES code_gitlab_push_events(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
