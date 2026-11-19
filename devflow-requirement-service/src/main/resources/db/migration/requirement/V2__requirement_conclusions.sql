CREATE TABLE requirement_conclusions (
    requirement_id CHAR(36) NOT NULL,
    version BIGINT NOT NULL,
    body MEDIUMTEXT NOT NULL,
    source VARCHAR(500) NOT NULL,
    actor_issuer VARCHAR(255) NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (requirement_id, version),
    CONSTRAINT fk_requirement_conclusion_version FOREIGN KEY (requirement_id, version)
        REFERENCES requirement_versions(requirement_id, version)
) CHARACTER SET utf8mb4;
