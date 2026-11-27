ALTER TABLE work_item_child_creations
 ADD COLUMN initial_assignee_issuer VARCHAR(255) NULL,
 ADD COLUMN initial_assignee_subject VARCHAR(255) NULL,
 ADD COLUMN initial_start_date DATE NULL,
 ADD COLUMN initial_due_date DATE NULL;
