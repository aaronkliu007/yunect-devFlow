CREATE INDEX idx_project_invitation_created ON project_invitations (tenant_id, project_id, created_at, id);
