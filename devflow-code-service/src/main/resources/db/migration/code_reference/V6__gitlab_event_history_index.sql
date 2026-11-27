CREATE INDEX ix_gitlab_bindings_repo ON code_gitlab_bindings(tenant_id(80),project_id(80),repository_id,id);
CREATE INDEX ix_gitlab_events_time ON code_gitlab_push_events(binding_id,received_at,id);
