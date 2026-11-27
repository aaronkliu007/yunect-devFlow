ALTER TABLE code_gitlab_typed_candidates
 ADD COLUMN resolved_item_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN retry_after DATETIME(6) NULL,
 ADD COLUMN attempts INT NOT NULL DEFAULT 0,
 ADD COLUMN processed_at DATETIME(6) NULL;
