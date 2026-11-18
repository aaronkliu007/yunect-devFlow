package com.yunect.devflow.project.internal;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

public final class ProjectSchemaMigrator {
    private ProjectSchemaMigrator() {}
    public static void migrate(DataSource dataSource) {
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration/project")
                .table("flyway_project_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();
    }
}
