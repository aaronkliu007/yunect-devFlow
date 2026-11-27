ALTER TABLE requirement_change_records ADD COLUMN posted_issuer VARCHAR(255) NULL, ADD COLUMN posted_subject VARCHAR(255) NULL, ADD COLUMN posted_at DATETIME(6) NULL;
