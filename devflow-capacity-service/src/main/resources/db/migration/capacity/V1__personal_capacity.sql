CREATE TABLE capacity_owners (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 UNIQUE KEY ux_capacity_owner (issuer,subject_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE capacity_personal_revisions (
 owner_id BIGINT NOT NULL,
 work_date DATE NOT NULL,
 revision BIGINT NOT NULL,
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 standard_hours DECIMAL(5,2) NULL,
 leave_hours DECIMAL(5,2) NULL,
 overtime_hours DECIMAL(5,2) NULL,
 note VARCHAR(1000) NOT NULL,
 recorded_at DATETIME(6) NOT NULL,
 PRIMARY KEY(owner_id,work_date,revision),
 UNIQUE KEY ux_capacity_request(request_id),
 CONSTRAINT fk_capacity_owner FOREIGN KEY(owner_id) REFERENCES capacity_owners(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
