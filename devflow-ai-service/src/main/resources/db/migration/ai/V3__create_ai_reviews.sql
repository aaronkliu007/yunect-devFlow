ALTER TABLE ai_runs ADD COLUMN review_revision BIGINT NOT NULL DEFAULT 0;
ALTER TABLE ai_runs ADD COLUMN review_finalized BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE ai_run_reviews (
    run_id CHAR(36) NOT NULL,
    revision BIGINT NOT NULL,
    content MEDIUMTEXT NOT NULL,
    decision VARCHAR(16) NOT NULL,
    reviewer_issuer VARCHAR(255) NOT NULL,
    reviewer_subject VARCHAR(255) NOT NULL,
    created_at VARCHAR(40) NOT NULL,
    PRIMARY KEY (run_id, revision),
    CONSTRAINT fk_ai_review_run FOREIGN KEY (run_id) REFERENCES ai_runs(id)
) CHARACTER SET utf8mb4;
