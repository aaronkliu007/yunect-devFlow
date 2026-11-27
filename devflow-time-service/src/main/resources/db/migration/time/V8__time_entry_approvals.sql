CREATE TABLE time_entry_approvals (
 entry_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision BIGINT NOT NULL,
 entry_version BIGINT NOT NULL
) ENGINE=InnoDB;
CREATE TABLE time_entry_approval_history (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 entry_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 expected_revision BIGINT NOT NULL,
 result_revision BIGINT NOT NULL,
 entry_version BIGINT NOT NULL,
 action VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 previous_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 result_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 reason VARCHAR(500) NOT NULL,
 actor_issuer VARCHAR(512) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL,
 changed_at DATETIME(6) NOT NULL,
 INDEX time_approval_history_entry (entry_key,result_revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
