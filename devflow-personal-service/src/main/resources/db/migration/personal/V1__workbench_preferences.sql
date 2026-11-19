CREATE TABLE workbench_preferences (
 issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 revision BIGINT NOT NULL,preset VARCHAR(32) NOT NULL,widget_order VARCHAR(512) NOT NULL,hidden_widgets VARCHAR(512) NOT NULL,
 PRIMARY KEY(issuer,subject_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE workbench_preference_events (
 request_id CHAR(36) PRIMARY KEY,issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 revision BIGINT NOT NULL,preset VARCHAR(32) NOT NULL,widget_order VARCHAR(512) NOT NULL,hidden_widgets VARCHAR(512) NOT NULL,created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_workbench_preference_owner FOREIGN KEY(issuer,subject_id) REFERENCES workbench_preferences(issuer,subject_id),
 UNIQUE KEY ux_workbench_preference_revision(issuer,subject_id,revision)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
