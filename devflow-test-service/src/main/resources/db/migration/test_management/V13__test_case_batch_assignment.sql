CREATE TABLE test_case_batch_assignments (
 request_id CHAR(36) PRIMARY KEY,case_id CHAR(36) NOT NULL,case_version BIGINT NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL,actor_subject VARCHAR(255) NOT NULL,payload_hash CHAR(64) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_test_case_batch_version FOREIGN KEY(case_id,case_version) REFERENCES test_case_versions(case_id,version)
) CHARACTER SET utf8mb4;
