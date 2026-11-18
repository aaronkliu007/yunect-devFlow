CREATE TABLE requirement_heads (
    id CHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(255) NOT NULL,
    project_id VARCHAR(255) NOT NULL,
    current_version BIGINT NOT NULL
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_versions (
    requirement_id CHAR(36) NOT NULL,
    version BIGINT NOT NULL,
    title VARCHAR(255) NOT NULL,
    description MEDIUMTEXT NOT NULL,
    PRIMARY KEY (requirement_id, version),
    CONSTRAINT fk_requirement_version FOREIGN KEY (requirement_id) REFERENCES requirement_heads(id)
) CHARACTER SET utf8mb4;
