CREATE TABLE time_period_locks (
 scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 locked_through DATE NULL,
 revision BIGINT NOT NULL
) ENGINE=InnoDB;
CREATE TABLE time_period_lock_history (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 expected_revision BIGINT NOT NULL,
 result_revision BIGINT NOT NULL,
 previous_date DATE NULL,
 locked_through DATE NULL,
 reason VARCHAR(500) NOT NULL,
 actor_issuer VARCHAR(512) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL,
 changed_at DATETIME(6) NOT NULL,
 INDEX time_lock_history_scope (scope_key,result_revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
