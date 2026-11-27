CREATE TABLE capacity_project_plans (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 person_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 person_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 work_date DATE NOT NULL,
 KEY idx_capacity_plan_project (tenant_id,project_id,work_date)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE capacity_project_plan_revisions (
 plan_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 revision BIGINT NOT NULL,
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 planned_hours DECIMAL(5,2) NOT NULL,
 note VARCHAR(1000) NOT NULL,
 actor_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 actor_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 recorded_at DATETIME(6) NOT NULL,
 PRIMARY KEY(plan_id,revision),
 CONSTRAINT fk_capacity_project_plan FOREIGN KEY(plan_id) REFERENCES capacity_project_plans(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
