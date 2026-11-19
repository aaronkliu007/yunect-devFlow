ALTER TABLE attachment_reservations ADD COLUMN object_key VARCHAR(1024) NULL, ADD COLUMN storage_scope VARCHAR(128) NULL, ADD COLUMN storage_owner VARCHAR(128) NULL;
