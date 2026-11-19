package com.yunect.devflow.design.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class DesignArtifactSchemaMigrator { private DesignArtifactSchemaMigrator() {} public static void migrate(DataSource ds) {Flyway.configure().dataSource(ds).locations("classpath:db/migration/design_artifact").table("flyway_design_artifact_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();} }
