ALTER TABLE code_gitlab_push_events
 ADD COLUMN before_revision VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN after_revision VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL;
