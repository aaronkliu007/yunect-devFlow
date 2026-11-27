package com.yunect.devflow.weekly.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class WeeklySchemaMigrator {
 private WeeklySchemaMigrator() {}
 public static void migrate(DataSource ds){Flyway.configure().dataSource(ds).locations("classpath:db/migration/weekly").table("flyway_weekly_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}
}
