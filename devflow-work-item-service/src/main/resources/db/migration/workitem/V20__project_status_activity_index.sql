CREATE INDEX idx_work_item_history_project_activity ON work_item_history (tenant_id, project_id, occurred_at, item_id, version);
