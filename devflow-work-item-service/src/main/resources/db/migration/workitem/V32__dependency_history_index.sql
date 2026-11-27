CREATE INDEX idx_dependency_events_prerequisite ON work_item_dependency_events
  (tenant_id, project_id, prerequisite_id, created_at, request_id);
