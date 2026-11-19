ALTER TABLE requirement_target_heads ADD COLUMN target_name VARCHAR(255) NULL;
ALTER TABLE requirement_target_events ADD COLUMN old_target_name VARCHAR(255) NULL, ADD COLUMN target_name VARCHAR(255) NULL;
