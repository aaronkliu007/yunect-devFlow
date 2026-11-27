CREATE TABLE time_activity_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    action VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    type_name VARCHAR(80) NULL,
    actor_issuer VARCHAR(512) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    INDEX time_activity_history_page (scope_key,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
