package com.yunect.devflow.app;

import com.yunect.devflow.security.local.LocalAccountSchema;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Explicit offline migration of the isolated control database only. */
final class ControlSchemaMigration {
    private ControlSchemaMigration() {}

    static void run(Map<String, String> environment) {
        Objects.requireNonNull(environment, "environment is required");
        if (!"tenant-module".equals(environment.get("DEVFLOW_DATA_ISOLATION_MODE")))
            throw new IllegalStateException("control migration requires tenant-module data isolation mode");
        var personal = environment.getOrDefault("DEVFLOW_MODULES_PERSONAL_WORKBENCH_ENABLED", "false");
        if (!"true".equalsIgnoreCase(personal) && !"false".equalsIgnoreCase(personal))
            throw new IllegalArgumentException("invalid personal workbench setting");
        var capacity = environment.getOrDefault("DEVFLOW_MODULES_CAPACITY_ENABLED", "false");
        if (!"true".equalsIgnoreCase(capacity) && !"false".equalsIgnoreCase(capacity))
            throw new IllegalArgumentException("invalid capacity setting");
        var url = required(environment, "SPRING_DATASOURCE_URL");
        if (!url.startsWith("jdbc:mysql://")) throw new IllegalArgumentException("a MySQL JDBC URL is required");
        var source = new DriverManagerDataSource(
                url,
                required(environment, "SPRING_DATASOURCE_USERNAME"),
                required(environment, "SPRING_DATASOURCE_PASSWORD"));
        if ("true".equalsIgnoreCase(personal))
            com.yunect.devflow.personal.internal.PersonalSchemaMigrator.requireSplitCompatible(source);
        if ("true".equalsIgnoreCase(capacity))
            com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.requireSplitCompatible(source);
        TenantSchemaMigrator.migrate(source);
        LocalAccountSchema.migrate(source);
        if ("true".equalsIgnoreCase(personal))
            com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrateGlobal(source);
        if ("true".equalsIgnoreCase(capacity))
            com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrateGlobal(source);
    }

    private static String required(Map<String, String> environment, String key) {
        var value = environment.get(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(key + " is required");
        return value;
    }
}
