CREATE TABLE weekly_project_snapshots (
 id CHAR(36) NOT NULL PRIMARY KEY, scope_key CHAR(64) NOT NULL, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 week_start DATE NOT NULL, captured_at DATETIME(6) NOT NULL, timezone VARCHAR(128) NOT NULL,
 capture_time VARCHAR(32) NOT NULL, window_duration VARCHAR(64) NOT NULL,
 UNIQUE KEY ux_weekly_scope_period (scope_key,week_start)
) CHARACTER SET utf8mb4;
CREATE TABLE weekly_project_snapshot_metrics (
 snapshot_id CHAR(36) NOT NULL, item_type VARCHAR(16) NOT NULL, status VARCHAR(32) NOT NULL, item_count BIGINT NOT NULL,
 PRIMARY KEY (snapshot_id,item_type,status), CONSTRAINT fk_weekly_metric_snapshot FOREIGN KEY (snapshot_id) REFERENCES weekly_project_snapshots(id)
) CHARACTER SET utf8mb4;
