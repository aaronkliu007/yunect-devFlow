package com.yunect.devflow.baseline.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class BaselineSchemaMigrator {private BaselineSchemaMigrator(){} public static void migrate(DataSource ds){Flyway.configure().dataSource(ds).locations("classpath:db/migration/baseline").table("flyway_baseline_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}}
