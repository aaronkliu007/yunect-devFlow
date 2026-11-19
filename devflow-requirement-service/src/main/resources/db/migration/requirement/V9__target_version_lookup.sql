CREATE INDEX idx_requirement_target_lookup ON requirement_target_heads (target_id, tenant_id(100), project_id(100), requirement_id);
