CREATE TABLE design_review_actions (
 request_id CHAR(36) PRIMARY KEY, review_id CHAR(36) NOT NULL,
 action_type VARCHAR(16) NOT NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 old_issuer VARCHAR(255) NOT NULL, old_subject VARCHAR(255) NOT NULL,
 new_issuer VARCHAR(255) NULL, new_subject VARCHAR(255) NULL,
 reason VARCHAR(1000) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_design_review_action FOREIGN KEY (review_id) REFERENCES design_artifact_reviews(id),
 INDEX ix_design_review_action_history(review_id,created_at,request_id)
) CHARACTER SET utf8mb4;
