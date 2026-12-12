CREATE TABLE test_review_disposition_heads (
 review_id CHAR(36) PRIMARY KEY, revision BIGINT NOT NULL, handled BOOLEAN NOT NULL,
 CONSTRAINT fk_review_disposition_head FOREIGN KEY(review_id) REFERENCES test_case_reviews(id)
) CHARACTER SET utf8mb4;
CREATE TABLE test_review_disposition_events (
 request_id CHAR(36) PRIMARY KEY, review_id CHAR(36) NOT NULL, revision BIGINT NOT NULL,
 handled BOOLEAN NOT NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_review_disposition_event FOREIGN KEY(review_id) REFERENCES test_case_reviews(id),
 UNIQUE KEY uq_review_disposition_revision(review_id, revision)
) CHARACTER SET utf8mb4;
