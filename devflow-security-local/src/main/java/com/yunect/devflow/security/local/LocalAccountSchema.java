package com.yunect.devflow.security.local;

import java.util.Objects;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

/** Separate migration history for the product's local authentication data. */
public final class LocalAccountSchema {
    private LocalAccountSchema() {}
    public static void migrate(DataSource source) {
        Flyway.configure().dataSource(Objects.requireNonNull(source)).locations("classpath:db/migration/local_auth")
                .table("flyway_local_auth_schema_history").baselineOnMigrate(true).baselineVersion("0").load().migrate();
    }
}
