ALTER TABLE weekly_project_policies ADD COLUMN test_metrics_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE weekly_project_policy_history ADD COLUMN test_metrics_enabled BOOLEAN NOT NULL DEFAULT FALSE;
