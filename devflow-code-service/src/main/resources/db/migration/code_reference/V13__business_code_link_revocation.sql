ALTER TABLE code_business_object_links
 ADD COLUMN revoked_at DATETIME(6) NULL,
 ADD COLUMN revoke_reason VARCHAR(1000) NULL,
 ADD COLUMN revoke_issuer VARCHAR(255) COLLATE utf8mb4_0900_bin NULL,
 ADD COLUMN revoke_subject VARCHAR(255) COLLATE utf8mb4_0900_bin NULL,
 ADD COLUMN revoke_request CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD UNIQUE KEY uq_business_code_revoke_request (revoke_request);
