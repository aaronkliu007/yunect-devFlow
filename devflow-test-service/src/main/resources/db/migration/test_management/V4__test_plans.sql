CREATE TABLE test_plans (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 title VARCHAR(255) NOT NULL, status VARCHAR(16) NOT NULL, version BIGINT NOT NULL,
 creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL,
 INDEX ix_test_plans_project(tenant_id(100),project_id(100),id)
) CHARACTER SET utf8mb4;
CREATE TABLE test_plan_cases (
 plan_id CHAR(36) NOT NULL, case_id CHAR(36) NOT NULL, case_version BIGINT NOT NULL,
 PRIMARY KEY(plan_id,case_id), CONSTRAINT fk_test_plan_case_plan FOREIGN KEY(plan_id) REFERENCES test_plans(id),
 CONSTRAINT fk_test_plan_case_version FOREIGN KEY(case_id,case_version) REFERENCES test_case_versions(case_id,version)
) CHARACTER SET utf8mb4;
CREATE TABLE test_plan_dispatches (
 request_id CHAR(36) PRIMARY KEY, plan_id CHAR(36) NOT NULL UNIQUE, expected_version BIGINT NOT NULL, assignee_issuer VARCHAR(255) NOT NULL,
 assignee_subject VARCHAR(255) NOT NULL, due_date DATE NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL, CONSTRAINT fk_test_dispatch_plan FOREIGN KEY(plan_id) REFERENCES test_plans(id)
) CHARACTER SET utf8mb4;
CREATE TABLE test_plan_assignment_links (
 plan_id CHAR(36) NOT NULL, assignment_id CHAR(36) NOT NULL PRIMARY KEY,
 CONSTRAINT fk_test_plan_link_plan FOREIGN KEY(plan_id) REFERENCES test_plans(id),
 CONSTRAINT fk_test_plan_link_assignment FOREIGN KEY(assignment_id) REFERENCES test_assignments(id)
) CHARACTER SET utf8mb4;
