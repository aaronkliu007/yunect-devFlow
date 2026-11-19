CREATE TABLE requirement_acceptance_owners (
 requirement_id CHAR(36) PRIMARY KEY,tenant_id VARCHAR(255) NOT NULL,project_id VARCHAR(255) NOT NULL,
 revision BIGINT NOT NULL,owner_issuer VARCHAR(255) NULL,owner_subject VARCHAR(255) NULL,
 CONSTRAINT fk_acceptance_owner_requirement FOREIGN KEY(requirement_id) REFERENCES requirement_heads(id),
 INDEX ix_acceptance_owner_lookup(tenant_id(100),project_id(100),owner_issuer(100),owner_subject(100),requirement_id)
) CHARACTER SET utf8mb4;
CREATE TABLE requirement_acceptance_owner_events (
 request_id CHAR(36) PRIMARY KEY,requirement_id CHAR(36) NOT NULL,revision BIGINT NOT NULL,expected_requirement_version BIGINT NOT NULL,
 old_issuer VARCHAR(255) NULL,old_subject VARCHAR(255) NULL,owner_issuer VARCHAR(255) NULL,owner_subject VARCHAR(255) NULL,
 actor_issuer VARCHAR(255) NOT NULL,actor_subject VARCHAR(255) NOT NULL,created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_acceptance_owner_event FOREIGN KEY(requirement_id) REFERENCES requirement_acceptance_owners(requirement_id),
 UNIQUE KEY ux_acceptance_owner_revision(requirement_id,revision)
) CHARACTER SET utf8mb4;
