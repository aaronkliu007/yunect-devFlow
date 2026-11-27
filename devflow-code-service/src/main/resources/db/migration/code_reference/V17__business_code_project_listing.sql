CREATE INDEX ix_business_code_project_active ON code_business_object_links (tenant_id, project_id, revoked_at, created_at, id);
