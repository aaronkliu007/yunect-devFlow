package com.yunect.devflow.app;

import com.yunect.devflow.security.api.TenantId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/** Checks a startup snapshot; provisioning a later tenant still requires resource activation. */
final class TenantResourceCoverage {
    private TenantResourceCoverage() {}

    static Set<TenantModuleDataSources.Key> validate(DataSource control, Set<TenantModuleDataSources.Key> keys, Environment environment) {
        Objects.requireNonNull(control);
        Objects.requireNonNull(keys);
        Objects.requireNonNull(environment);
        var tenants = new JdbcTemplate(control).queryForList(
                "SELECT tenant_id FROM tenant_registry WHERE status='ACTIVE' ORDER BY tenant_id", String.class);
        var checked = new java.util.HashSet<TenantModuleDataSources.Key>();
        for (var tenant : tenants) checked.addAll(requireTenant(new TenantId(tenant), keys, environment));
        return Set.copyOf(checked);
    }

    static Set<TenantModuleDataSources.Key> requireTenant(TenantId tenant, Set<TenantModuleDataSources.Key> keys, Environment environment) {
        var checked = new java.util.HashSet<TenantModuleDataSources.Key>();
        for (var module : requiredModules(environment)) {
            var key = new TenantModuleDataSources.Key(tenant, module);
            if (!keys.contains(key))
                throw new IllegalStateException("active tenant resource missing: tenant=" + tenant.value() + " module=" + module);
            checked.add(key);
        }
        return Set.copyOf(checked);
    }

    private static List<String> requiredModules(Environment environment) {
        var required = new ArrayList<String>();
        if (enabled(environment, "project", true)) required.add("project");
        if (enabled(environment, "work-item", true)) required.add("work-item");
        for (var module : List.of("requirement", "test-management", "time", "release", "weekly", "baseline", "capacity", "design-artifact", "attachments", "code-reference"))
            if (enabled(environment, module, false)) required.add(module);
        if (enabled(environment, "personal-workbench", false)
                && environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false))
            required.add("personal-workbench");
        return required;
    }

    private static boolean enabled(Environment environment, String module, boolean defaultValue) {
        return environment.getProperty("devflow.modules." + module + ".enabled", Boolean.class, defaultValue);
    }
}
