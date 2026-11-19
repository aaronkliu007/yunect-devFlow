CREATE TABLE test_evidence_reservations (
 id CHAR(36) PRIMARY KEY,tenant_id VARCHAR(255) NOT NULL,project_id VARCHAR(255) NOT NULL,
 case_id CHAR(36) NOT NULL,execution_id CHAR(36) NOT NULL,original_filename VARCHAR(255) NOT NULL,
 content_type VARCHAR(255) NOT NULL,content_length BIGINT NOT NULL,sha256 CHAR(64) NOT NULL,
 creator_issuer VARCHAR(255) NOT NULL,creator_subject VARCHAR(255) NOT NULL,status VARCHAR(16) NOT NULL,
 object_key VARCHAR(1024),storage_scope VARCHAR(255),storage_owner VARCHAR(255),created_at DATETIME(6) NOT NULL,
 delete_request_id CHAR(36),deleted_by_issuer VARCHAR(255),deleted_by_subject VARCHAR(255),deleted_at DATETIME(6),
 UNIQUE KEY uq_test_evidence_delete_request(delete_request_id),
 INDEX ix_test_evidence_execution(tenant_id,project_id,case_id,execution_id,status,id)
) CHARACTER SET utf8mb4;
