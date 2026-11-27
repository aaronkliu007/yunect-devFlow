CREATE TABLE code_gitlab_typed_candidates (
 event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 object_type VARCHAR(8) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 object_number BIGINT NOT NULL,
 state VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'PENDING',
 created_at DATETIME(6) NOT NULL,
 PRIMARY KEY(event_id,revision,object_type,object_number),
 INDEX ix_gitlab_typed_state(state,event_id),
 CONSTRAINT fk_gitlab_typed_event FOREIGN KEY(event_id) REFERENCES code_gitlab_push_events(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
