CREATE TABLE requirement_excel_update_batches (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 state VARCHAR(16) NOT NULL, confirm_request_id CHAR(36), created_at DATETIME(6) NOT NULL,
 expires_at DATETIME(6) NOT NULL, confirmed_at DATETIME(6),
 INDEX ix_requirement_excel_update_expiry (state,expires_at,id)
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_excel_update_rows (
 batch_id CHAR(36) NOT NULL, row_index INT NOT NULL, requirement_id CHAR(36) NOT NULL,
 public_number BIGINT NOT NULL, expected_version BIGINT NOT NULL,
 old_title VARCHAR(255) NOT NULL, old_description MEDIUMTEXT NOT NULL,
 new_title VARCHAR(255) NOT NULL, new_description MEDIUMTEXT NOT NULL,
 PRIMARY KEY(batch_id,row_index), UNIQUE KEY ux_excel_update_requirement(batch_id,requirement_id),
 CONSTRAINT fk_requirement_excel_update_batch FOREIGN KEY(batch_id) REFERENCES requirement_excel_update_batches(id)
) CHARACTER SET utf8mb4;
