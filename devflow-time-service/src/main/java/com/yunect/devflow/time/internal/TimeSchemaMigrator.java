package com.yunect.devflow.time.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class TimeSchemaMigrator {
    private TimeSchemaMigrator() {}
    public static void migrate(DataSource dataSource) {
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration/time")
            .table("flyway_time_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();
    }
}
