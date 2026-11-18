package com.yunect.devflow.requirement.internal;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

public final class RequirementSchemaMigrator {
    private RequirementSchemaMigrator() {}
    public static void migrate(DataSource dataSource) {
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration/requirement")
                .table("flyway_requirement_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();
    }
}
