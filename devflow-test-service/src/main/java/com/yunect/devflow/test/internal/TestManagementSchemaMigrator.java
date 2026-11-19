package com.yunect.devflow.test.internal;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
public final class TestManagementSchemaMigrator {
    private TestManagementSchemaMigrator() {}
    public static void migrate(DataSource ds) { Flyway.configure().dataSource(ds).locations("classpath:db/migration/test_management").table("flyway_test_management_history").baselineOnMigrate(true).baselineVersion("0").load().migrate(); }
}
