CREATE TABLE work_item_initial_plans (
  item_id CHAR(36) NOT NULL PRIMARY KEY,
  tenant_id VARCHAR(128) NOT NULL,
  project_id VARCHAR(128) NOT NULL,
  actor_issuer VARCHAR(255) NOT NULL,
  actor_subject VARCHAR(255) NOT NULL,
  assignee_issuer VARCHAR(255),
  assignee_subject VARCHAR(255),
  start_date DATE,
  due_date DATE
);
