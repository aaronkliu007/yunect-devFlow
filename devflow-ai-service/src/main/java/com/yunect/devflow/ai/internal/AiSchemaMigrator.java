package com.yunect.devflow.ai.internal;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

public final class AiSchemaMigrator {
    private AiSchemaMigrator() {}
    public static void migrate(DataSource dataSource) {
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration/ai")
                .table("flyway_ai_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();
    }
}
