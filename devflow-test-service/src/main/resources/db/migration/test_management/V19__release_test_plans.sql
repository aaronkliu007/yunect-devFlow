CREATE TABLE test_release_plan_links (
 version_id CHAR(36) NOT NULL,
 plan_id CHAR(36) NOT NULL,
 PRIMARY KEY (version_id, plan_id),
 CONSTRAINT fk_release_plan_test_plan FOREIGN KEY (plan_id) REFERENCES test_plans(id)
) CHARACTER SET utf8mb4;
