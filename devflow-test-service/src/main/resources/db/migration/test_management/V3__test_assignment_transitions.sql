CREATE TABLE test_assignment_transitions (
 request_id CHAR(36) PRIMARY KEY, assignment_id CHAR(36) NOT NULL, action VARCHAR(16) NOT NULL,
 new_assignment_id CHAR(36) NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 reason VARCHAR(1000) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_test_transition_assignment FOREIGN KEY(assignment_id) REFERENCES test_assignments(id),
 CONSTRAINT fk_test_transition_new_assignment FOREIGN KEY(new_assignment_id) REFERENCES test_assignments(id),
 INDEX ix_test_transition_assignment(assignment_id, created_at, request_id)
) CHARACTER SET utf8mb4;
