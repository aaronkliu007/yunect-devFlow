CREATE TABLE requirement_excel_batches (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 state VARCHAR(16) NOT NULL, confirm_request_id CHAR(36), created_at DATETIME(6) NOT NULL, expires_at DATETIME(6) NOT NULL,
 confirmed_at DATETIME(6)
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_excel_confirmations (
 content_hash CHAR(64) PRIMARY KEY, batch_id CHAR(36) NOT NULL UNIQUE,
 CONSTRAINT fk_requirement_excel_confirmation FOREIGN KEY(batch_id) REFERENCES requirement_excel_batches(id)
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_excel_rows (
 batch_id CHAR(36) NOT NULL, row_index INT NOT NULL, requirement_id CHAR(36) NOT NULL,
 title VARCHAR(255) NOT NULL, description MEDIUMTEXT NOT NULL,
 PRIMARY KEY(batch_id,row_index), UNIQUE KEY requirement_excel_row_id(requirement_id),
 CONSTRAINT fk_requirement_excel_batch FOREIGN KEY(batch_id) REFERENCES requirement_excel_batches(id)
) CHARACTER SET utf8mb4;
