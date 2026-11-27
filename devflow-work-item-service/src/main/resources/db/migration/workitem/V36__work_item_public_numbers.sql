-- One immutable sequence shared by tasks and defects. Existing work items receive numbers during migration.
ALTER TABLE work_items ADD COLUMN public_number BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    ADD UNIQUE KEY uq_work_items_public_number (public_number);
