CREATE TABLE work_item_attachment_reservations (
 id CHAR(36) PRIMARY KEY, tenant_id VARCHAR(255) NOT NULL, project_id VARCHAR(255) NOT NULL,
 work_item_id CHAR(36) NOT NULL, original_filename VARCHAR(255) NOT NULL,
 content_type VARCHAR(255) NOT NULL, content_length BIGINT NOT NULL, sha256 CHAR(64) NOT NULL,
 creator_issuer VARCHAR(255) NOT NULL, creator_subject VARCHAR(255) NOT NULL, status VARCHAR(16) NOT NULL,
 object_key VARCHAR(1024), storage_scope VARCHAR(255), storage_owner VARCHAR(255), created_at DATETIME(6) NOT NULL,
 delete_request_id CHAR(36), deleted_by_issuer VARCHAR(255), deleted_by_subject VARCHAR(255), deleted_at DATETIME(6),
 UNIQUE KEY uq_work_attachment_delete_request(delete_request_id),
 INDEX ix_work_attachment_item(tenant_id,project_id,work_item_id,status,id)
) CHARACTER SET utf8mb4;
