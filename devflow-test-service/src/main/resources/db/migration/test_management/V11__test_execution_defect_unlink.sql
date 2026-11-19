ALTER TABLE test_execution_defect_links
 DROP INDEX uq_execution_defect,
 ADD COLUMN revoked_at DATETIME(6),
 ADD COLUMN revoked_issuer VARCHAR(255),
 ADD COLUMN revoked_subject VARCHAR(255),
 ADD COLUMN revoke_request_id CHAR(36),
 ADD COLUMN revoke_reason VARCHAR(500),
 ADD COLUMN active_defect CHAR(36) GENERATED ALWAYS AS (IF(revoked_at IS NULL,defect_id,NULL)) STORED,
 ADD UNIQUE KEY uq_active_execution_defect(execution_id,active_defect),
 ADD UNIQUE KEY uq_execution_defect_revoke(revoke_request_id);
