package com.yunect.devflow.app;

import com.yunect.devflow.security.local.LocalAccountSchema;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import java.util.Map;
import java.util.Objects;
import org.springframework.core.env.Environment;

/** Explicit offline migration of the isolated control database only. */
final class ControlSchemaMigration {
    private ControlSchemaMigration() {}

    static void run(Map<String, String> environment) {
        Objects.requireNonNull(environment, "environment is required");
        Environment configuration = LocalTenantBootstrapCommand.loadConfiguration(environment);
        if (!"tenant-module".equals(configuration.getProperty("devflow.data-isolation.mode")))
            throw new IllegalStateException("control migration requires tenant-module data isolation mode");
        boolean personal = enabled(configuration, "devflow.modules.personal-workbench.enabled");
        boolean capacity = enabled(configuration, "devflow.modules.capacity.enabled");
        var source = LocalCommandDataSource.from(configuration);
        if (personal)
            com.yunect.devflow.personal.internal.PersonalSchemaMigrator.requireSplitCompatible(source);
        if (capacity)
            com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.requireSplitCompatible(source);
        TenantSchemaMigrator.migrate(source);
        LocalAccountSchema.migrate(source);
        if (personal)
            com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrateGlobal(source);
        if (capacity)
            com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrateGlobal(source);
    }

    private static boolean enabled(Environment configuration, String property) {
        String value = configuration.getProperty(property, "false");
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        throw new IllegalArgumentException("invalid " + property);
    }
}
