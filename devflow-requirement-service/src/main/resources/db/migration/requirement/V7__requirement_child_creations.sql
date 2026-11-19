CREATE TABLE requirement_child_creations (
 request_id CHAR(36) PRIMARY KEY, parent_id CHAR(36) NOT NULL, parent_version BIGINT NOT NULL,
 child_id CHAR(36) NOT NULL UNIQUE, actor_issuer VARCHAR(255) NOT NULL, actor_subject VARCHAR(255) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_child_creation_parent FOREIGN KEY(parent_id) REFERENCES requirement_heads(id),
 CONSTRAINT fk_child_creation_child FOREIGN KEY(child_id) REFERENCES requirement_heads(id)
) CHARACTER SET utf8mb4;
