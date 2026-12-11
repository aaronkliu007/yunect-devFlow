package com.yunect.devflow.app;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

/** Read-only check: isolated deployments must run explicit migrations before starting. */
final class ControlSchemaReadiness {
    private ControlSchemaReadiness() {}

    static void verify(DataSource source, String location, String history) {
        var flyway = Flyway.configure().dataSource(source).locations(location).table(history)
                .baselineOnMigrate(true).baselineVersion("0").load();
        var info = flyway.info();
        if (info.applied().length == 0 || info.pending().length != 0)
            throw new IllegalStateException("control database migrations are missing or pending");
        flyway.validate();
    }
}
