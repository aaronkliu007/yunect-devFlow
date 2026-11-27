CREATE TABLE weekly_project_reports (
 id CHAR(36) NOT NULL PRIMARY KEY, snapshot_id CHAR(36) NOT NULL UNIQUE,
 state VARCHAR(16) NOT NULL, version BIGINT NOT NULL, summary TEXT NOT NULL, risks TEXT NOT NULL,
 creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL, updated_at DATETIME(6) NOT NULL,
 submit_request_id CHAR(36) NULL, submitter_issuer VARCHAR(255) NULL, submitter_subject VARCHAR(255) NULL,
 submitted_at DATETIME(6) NULL,
 CONSTRAINT fk_weekly_report_snapshot FOREIGN KEY (snapshot_id) REFERENCES weekly_project_snapshots(id)
) CHARACTER SET utf8mb4;
