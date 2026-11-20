package com.yunect.devflow.code.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class CodeReferenceSchemaMigrator {private CodeReferenceSchemaMigrator(){} public static void migrate(DataSource ds){Flyway.configure().dataSource(ds).locations("classpath:db/migration/code_reference").table("flyway_code_reference_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();}}
