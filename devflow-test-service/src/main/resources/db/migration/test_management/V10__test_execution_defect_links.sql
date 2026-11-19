CREATE TABLE test_execution_defect_links (
 request_id CHAR(36) PRIMARY KEY,
 execution_id CHAR(36) NOT NULL,
 defect_id CHAR(36) NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_execution_defect_link FOREIGN KEY(execution_id) REFERENCES test_executions(id),
 UNIQUE KEY uq_execution_defect (execution_id, defect_id)
) CHARACTER SET utf8mb4;
