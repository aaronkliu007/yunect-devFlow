CREATE TABLE personal_order_heads (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 subject_id VARCHAR(255) COLLATE utf8mb4_0900_bin NOT NULL,
 revision BIGINT NOT NULL,
 UNIQUE KEY ux_order_owner (issuer, subject_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE personal_order_items (
 owner_id BIGINT NOT NULL,
 tenant_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 project_id VARCHAR(128) COLLATE utf8mb4_0900_bin NOT NULL,
 item_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 position_no INT NOT NULL,
 PRIMARY KEY(owner_id, tenant_id, project_id, item_id),
 UNIQUE KEY ux_order_position(owner_id, position_no),
 CONSTRAINT fk_order_owner FOREIGN KEY(owner_id) REFERENCES personal_order_heads(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
CREATE TABLE personal_order_events (
 request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
 owner_id BIGINT NOT NULL,
 expected_revision BIGINT NOT NULL,
 content_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 result_revision BIGINT NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_order_event_owner FOREIGN KEY(owner_id) REFERENCES personal_order_heads(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4;
