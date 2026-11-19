CREATE TABLE test_assignments (
 id CHAR(36) PRIMARY KEY, case_id CHAR(36) NOT NULL, case_version BIGINT NOT NULL,
 assignee_issuer VARCHAR(255) NOT NULL, assignee_subject VARCHAR(255) NOT NULL,
 assigner_issuer VARCHAR(255) NOT NULL, assigner_subject VARCHAR(255) NOT NULL,
 due_date DATE NULL, status VARCHAR(16) NOT NULL, execution_id CHAR(36) NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_test_assignment_version FOREIGN KEY(case_id, case_version) REFERENCES test_case_versions(case_id, version),
 CONSTRAINT fk_test_assignment_execution FOREIGN KEY(execution_id) REFERENCES test_executions(id),
 INDEX ix_test_assignment_owner(assignee_issuer(100), assignee_subject(100), status, id)
) CHARACTER SET utf8mb4;
CREATE TABLE test_assignment_execution_links (
 execution_id CHAR(36) PRIMARY KEY, assignment_id CHAR(36) NOT NULL,
 CONSTRAINT fk_test_link_execution FOREIGN KEY(execution_id) REFERENCES test_executions(id),
 CONSTRAINT fk_test_link_assignment FOREIGN KEY(assignment_id) REFERENCES test_assignments(id),
 INDEX ix_test_link_assignment(assignment_id, execution_id)
) CHARACTER SET utf8mb4;
