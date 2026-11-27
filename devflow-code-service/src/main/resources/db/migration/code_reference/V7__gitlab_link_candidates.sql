ALTER TABLE code_gitlab_push_events ADD COLUMN candidate_overflow BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE code_gitlab_link_candidates (
 event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 work_item_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 state VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'PENDING',
 created_at DATETIME(6) NOT NULL,
 PRIMARY KEY(event_id,revision,work_item_id),
 INDEX ix_gitlab_candidates_state(state,event_id),
 CONSTRAINT fk_gitlab_candidate_event FOREIGN KEY(event_id) REFERENCES code_gitlab_push_events(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
