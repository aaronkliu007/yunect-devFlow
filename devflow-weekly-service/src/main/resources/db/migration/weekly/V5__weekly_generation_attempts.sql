CREATE TABLE weekly_generation_attempts (
 id CHAR(36) NOT NULL PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 week_start DATE NOT NULL, attempted_at DATETIME(6) NOT NULL, outcome VARCHAR(24) NOT NULL,
 report_id CHAR(36) NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 INDEX ix_weekly_generation_project (tenant_id(100),project_id(100),week_start,attempted_at)
) CHARACTER SET utf8mb4;
