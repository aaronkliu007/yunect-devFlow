ALTER TABLE weekly_capture_attempts ADD COLUMN reason_code VARCHAR(32) NULL;
ALTER TABLE weekly_generation_attempts ADD COLUMN reason_code VARCHAR(32) NULL;
