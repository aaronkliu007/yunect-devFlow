CREATE TABLE time_activities (
    scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    activity_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(80) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    active BOOLEAN NOT NULL,
    version BIGINT NOT NULL,
    PRIMARY KEY (scope_key, activity_id),
    UNIQUE KEY time_activity_name (scope_key, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
