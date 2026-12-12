CREATE TABLE release_review_disposition_heads (
 assignment_id CHAR(36) PRIMARY KEY, revision BIGINT NOT NULL, handled BOOLEAN NOT NULL,
 CONSTRAINT fk_release_disposition_head FOREIGN KEY (assignment_id) REFERENCES release_review_assignments(id)
) CHARACTER SET utf8mb4;
CREATE TABLE release_review_disposition_events (
 request_id CHAR(36) PRIMARY KEY, assignment_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 handled BOOLEAN NOT NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_release_disposition_event FOREIGN KEY (assignment_id) REFERENCES release_review_assignments(id),
 UNIQUE KEY uq_release_disposition_revision (assignment_id, revision)
) CHARACTER SET utf8mb4;
