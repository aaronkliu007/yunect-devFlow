CREATE INDEX idx_release_assignments_requester ON release_review_assignments
 (tenant_id(64), project_id(64), requester_issuer(48), requester_subject(48), state, sequence_id);
