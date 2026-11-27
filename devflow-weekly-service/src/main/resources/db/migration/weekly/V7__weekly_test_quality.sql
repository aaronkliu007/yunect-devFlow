CREATE TABLE weekly_snapshot_test_quality (
 snapshot_id CHAR(36) NOT NULL PRIMARY KEY, availability VARCHAR(24) NOT NULL,
 from_utc DATETIME(6) NOT NULL, until_utc DATETIME(6) NOT NULL,
 passed BIGINT NULL, failed BIGINT NULL, blocked BIGINT NULL, skipped BIGINT NULL, unknown_count BIGINT NULL,
 CONSTRAINT fk_weekly_quality_snapshot FOREIGN KEY (snapshot_id) REFERENCES weekly_project_snapshots(id)
) CHARACTER SET utf8mb4;
