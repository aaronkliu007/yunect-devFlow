CREATE INDEX idx_work_items_type_paging ON work_items (tenant_id, project_id, item_type, created_at, id);
