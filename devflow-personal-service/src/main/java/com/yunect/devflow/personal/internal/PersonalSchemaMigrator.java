package com.yunect.devflow.personal.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class PersonalSchemaMigrator {private PersonalSchemaMigrator(){}public static void migrate(DataSource ds){Flyway.configure().dataSource(ds).locations("classpath:db/migration/personal").table("flyway_personal_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}}
