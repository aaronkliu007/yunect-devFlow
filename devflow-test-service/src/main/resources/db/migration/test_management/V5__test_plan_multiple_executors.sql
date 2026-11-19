CREATE INDEX ix_test_plan_dispatch_plan ON test_plan_dispatches(plan_id);
ALTER TABLE test_plan_dispatches DROP INDEX plan_id;
