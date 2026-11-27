CREATE TABLE weekly_project_policies (
 scope_key CHAR(64) NOT NULL PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 required BOOLEAN NOT NULL, owner_issuer VARCHAR(255) NULL, owner_subject VARCHAR(255) NULL, version BIGINT NOT NULL
) CHARACTER SET utf8mb4;
CREATE TABLE weekly_project_policy_history (
 scope_key CHAR(64) NOT NULL, version BIGINT NOT NULL, required BOOLEAN NOT NULL,
 owner_issuer VARCHAR(255) NULL, owner_subject VARCHAR(255) NULL, actor_issuer VARCHAR(255) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL, changed_at DATETIME(6) NOT NULL,
 PRIMARY KEY (scope_key,version), CONSTRAINT fk_weekly_policy_history FOREIGN KEY (scope_key) REFERENCES weekly_project_policies(scope_key)
) CHARACTER SET utf8mb4;
