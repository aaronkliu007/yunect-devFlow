CREATE TABLE test_review_transitions (
 request_id CHAR(36) PRIMARY KEY, review_id CHAR(36) NOT NULL, action VARCHAR(16) NOT NULL,
 new_review_id CHAR(36) NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 reason VARCHAR(1000) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_test_review_transition_review FOREIGN KEY(review_id) REFERENCES test_case_reviews(id),
 CONSTRAINT fk_test_review_transition_new FOREIGN KEY(new_review_id) REFERENCES test_case_reviews(id),
 INDEX ix_test_review_transition_review(review_id,created_at,request_id)
) CHARACTER SET utf8mb4;
