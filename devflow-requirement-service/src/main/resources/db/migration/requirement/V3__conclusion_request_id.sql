ALTER TABLE requirement_conclusions ADD COLUMN request_id CHAR(36) NULL;
CREATE UNIQUE INDEX uq_requirement_conclusions_request_id ON requirement_conclusions(request_id);
