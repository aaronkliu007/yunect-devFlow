CREATE TABLE capacity_project_daily_snapshots (
 id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 scope_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 work_date DATE NOT NULL,
 captured_at DATETIME(6) NOT NULL,
 zone_id VARCHAR(80) CHARACTER SET ascii NOT NULL,
 UNIQUE KEY ux_capacity_project_date(scope_key,work_date)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE capacity_project_daily_snapshot_members (
 snapshot_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 person_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 person_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 planned_hours DECIMAL(10,2) NULL,
 reported_hours DECIMAL(10,2) NULL,
 PRIMARY KEY(snapshot_id,person_issuer,person_subject),
 CONSTRAINT fk_capacity_daily_snapshot FOREIGN KEY(snapshot_id) REFERENCES capacity_project_daily_snapshots(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
