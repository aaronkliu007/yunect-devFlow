CREATE TABLE test_case_heads (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 current_version BIGINT NOT NULL, creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL
) CHARACTER SET utf8mb4;
CREATE INDEX ix_test_cases_project ON test_case_heads(tenant_id, project_id, id);
CREATE TABLE test_case_versions (
 case_id CHAR(36) NOT NULL, version BIGINT NOT NULL, title VARCHAR(255) NOT NULL,
 steps MEDIUMTEXT NOT NULL, expected MEDIUMTEXT NOT NULL, requirement_id CHAR(36), requirement_version BIGINT,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 PRIMARY KEY(case_id, version), CONSTRAINT fk_test_case_version FOREIGN KEY(case_id) REFERENCES test_case_heads(id)
) CHARACTER SET utf8mb4;
CREATE TABLE test_executions (
 id CHAR(36) PRIMARY KEY, case_id CHAR(36) NOT NULL, case_version BIGINT NOT NULL,
 result VARCHAR(16) NOT NULL, notes MEDIUMTEXT NOT NULL, actor_issuer VARCHAR(255) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL, executed_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_test_execution_version FOREIGN KEY(case_id, case_version) REFERENCES test_case_versions(case_id, version),
 INDEX ix_test_executions_case(case_id, executed_at, id)
) CHARACTER SET utf8mb4;
