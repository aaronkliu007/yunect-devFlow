CREATE TABLE time_activity_policies (
    scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    strict_mode BOOLEAN NOT NULL DEFAULT false,
    version BIGINT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
