CREATE TABLE test_case_batch_reviews (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 case_id CHAR(36) NOT NULL,
 case_version BIGINT NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 created_at DATETIME(6) NOT NULL,
 FOREIGN KEY (case_id,case_version) REFERENCES test_case_versions(case_id,version)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
