ALTER TABLE code_gitlab_typed_candidates ADD COLUMN missing_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE code_gitlab_link_candidates ADD COLUMN missing_attempts INT NOT NULL DEFAULT 0;
