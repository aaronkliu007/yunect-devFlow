package com.yunect.devflow.workitem.internal;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

public final class WorkItemSchemaMigrator {
    private WorkItemSchemaMigrator() {}
    public static void migrate(DataSource dataSource) {
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration/workitem")
                .table("flyway_workitem_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();
    }
}
