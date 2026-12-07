package com.yunect.devflow.tenant.internal;

import org.flywaydb.core.Flyway;

import javax.sql.DataSource;
import java.util.Objects;

public final class TenantSchemaMigrator {

    private TenantSchemaMigrator() {
    }

    public static void migrate(DataSource dataSource) {
        Flyway.configure()
                .dataSource(Objects.requireNonNull(dataSource, "dataSource must not be null"))
                .locations("classpath:db/migration/tenant")
                .baselineOnMigrate(true).baselineVersion("0")
                .load()
                .migrate();
    }
}
