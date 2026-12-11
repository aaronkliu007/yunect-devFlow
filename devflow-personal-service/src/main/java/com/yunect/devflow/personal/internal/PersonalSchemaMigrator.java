package com.yunect.devflow.personal.internal;

import java.sql.SQLException;
import java.util.Objects;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

public final class PersonalSchemaMigrator {
    private PersonalSchemaMigrator() {}

    public static void migrate(DataSource source) {
        migrate(source, "classpath:db/migration/personal", "flyway_personal_schema_history");
    }

    /** Reject legacy schemas until an operator has planned and verified data migration. */
    public static void requireSplitCompatible(DataSource source) {
        try (var c = Objects.requireNonNull(source).getConnection();
                var stmt = c.prepareStatement("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='flyway_personal_schema_history'");
                var rs = stmt.executeQuery()) {
            if (rs.next() && rs.getInt(1) != 0)
                throw new IllegalStateException("legacy personal schema requires an explicit data migration");
        } catch (SQLException failure) {
            throw new IllegalStateException("cannot inspect personal schema history", failure);
        }
    }

    public static void migrateGlobal(DataSource source) {
        requireSplitCompatible(source);
        migrate(source, "classpath:db/migration/personal_global", "flyway_personal_global_history");
    }

    public static void migrateTenant(DataSource source) {
        requireSplitCompatible(source);
        migrate(source, "classpath:db/migration/personal_tenant", "flyway_personal_tenant_history");
    }

    private static void migrate(DataSource source, String location, String history) {
        Flyway.configure().dataSource(Objects.requireNonNull(source)).locations(location).table(history)
                .baselineOnMigrate(true).baselineVersion("0").load().migrate();
    }
}
