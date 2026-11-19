CREATE TABLE test_plan_batch_dispatches (
 request_id CHAR(36) PRIMARY KEY, plan_id CHAR(36) NOT NULL,
 expected_version BIGINT NOT NULL, actor_issuer VARCHAR(255) NOT NULL,
 actor_subject VARCHAR(255) NOT NULL, payload_hash CHAR(64) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_test_plan_batch_plan FOREIGN KEY(plan_id) REFERENCES test_plans(id)
) CHARACTER SET utf8mb4;
