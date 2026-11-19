CREATE TABLE design_artifact_reviews (
 id CHAR(36) PRIMARY KEY, artifact_id CHAR(36) NOT NULL, artifact_version BIGINT NOT NULL,
 reviewer_issuer VARCHAR(255) NOT NULL, reviewer_subject VARCHAR(255) NOT NULL,
 requester_issuer VARCHAR(255) NOT NULL, requester_subject VARCHAR(255) NOT NULL,
 status VARCHAR(16) NOT NULL, decision VARCHAR(24) NULL, notes TEXT NULL, result_request_id CHAR(36) NULL UNIQUE,
 created_at DATETIME(6) NOT NULL, completed_at DATETIME(6) NULL,
 CONSTRAINT fk_design_review_version FOREIGN KEY(artifact_id,artifact_version) REFERENCES design_artifact_versions(artifact_id,version),
 INDEX ix_design_review_owner(reviewer_issuer(100),reviewer_subject(100),status,id),INDEX ix_design_review_artifact(artifact_id,id)
) CHARACTER SET utf8mb4;
