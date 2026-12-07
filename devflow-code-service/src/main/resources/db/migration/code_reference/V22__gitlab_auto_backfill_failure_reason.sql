ALTER TABLE code_gitlab_auto_backfill
 ADD COLUMN failure_reason VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL;
