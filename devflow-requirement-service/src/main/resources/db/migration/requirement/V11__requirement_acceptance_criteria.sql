CREATE TABLE requirement_acceptance_criteria (
 requirement_id CHAR(36) NOT NULL, version BIGINT NOT NULL, criteria MEDIUMTEXT NOT NULL,
 PRIMARY KEY(requirement_id,version), CONSTRAINT fk_criteria_version FOREIGN KEY(requirement_id,version) REFERENCES requirement_versions(requirement_id,version)
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_criteria_events (
 request_id CHAR(36) PRIMARY KEY, requirement_id CHAR(36) NOT NULL, version BIGINT NOT NULL,
 expected_version BIGINT NOT NULL, criteria MEDIUMTEXT NOT NULL, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_criteria_event FOREIGN KEY(requirement_id,version) REFERENCES requirement_versions(requirement_id,version),
 UNIQUE KEY ux_criteria_event_version(requirement_id,version)
) CHARACTER SET utf8mb4;
