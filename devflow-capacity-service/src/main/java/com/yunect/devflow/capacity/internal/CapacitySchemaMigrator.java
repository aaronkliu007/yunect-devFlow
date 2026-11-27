package com.yunect.devflow.capacity.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class CapacitySchemaMigrator {
 private CapacitySchemaMigrator(){}
 public static void migrate(DataSource ds){Flyway.configure().dataSource(ds).locations("classpath:db/migration/capacity").table("flyway_capacity_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}
}
