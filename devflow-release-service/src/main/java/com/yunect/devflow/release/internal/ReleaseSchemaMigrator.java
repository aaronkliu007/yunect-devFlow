package com.yunect.devflow.release.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class ReleaseSchemaMigrator {
 private ReleaseSchemaMigrator(){}
 public static void migrate(DataSource ds){Flyway.configure().dataSource(ds).locations("classpath:db/migration/release").table("flyway_release_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}
}
