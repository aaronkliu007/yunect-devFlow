CREATE TABLE test_case_reviews (
 id CHAR(36) PRIMARY KEY, case_id CHAR(36) NOT NULL, case_version BIGINT NOT NULL,
 reviewer_issuer VARCHAR(255) NOT NULL, reviewer_subject VARCHAR(255) NOT NULL,
 requester_issuer VARCHAR(255) NOT NULL, requester_subject VARCHAR(255) NOT NULL,
 status VARCHAR(16) NOT NULL, decision VARCHAR(24) NULL, notes TEXT NULL, result_request_id CHAR(36) NULL UNIQUE,
 created_at DATETIME(6) NOT NULL, completed_at DATETIME(6) NULL,
 CONSTRAINT fk_test_review_version FOREIGN KEY(case_id,case_version) REFERENCES test_case_versions(case_id,version),
 INDEX ix_test_review_owner(reviewer_issuer(100),reviewer_subject(100),status,id), INDEX ix_test_review_case(case_id,id)
) CHARACTER SET utf8mb4;
