CREATE INDEX ix_test_execution_actor_date ON test_executions(actor_issuer(100), actor_subject(100), executed_at, id);
