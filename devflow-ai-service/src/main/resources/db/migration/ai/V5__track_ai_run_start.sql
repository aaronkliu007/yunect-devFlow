ALTER TABLE ai_runs ADD COLUMN started_at DATETIME(6) NULL;
UPDATE ai_runs SET started_at = UTC_TIMESTAMP(6) WHERE status = 'RUNNING';
