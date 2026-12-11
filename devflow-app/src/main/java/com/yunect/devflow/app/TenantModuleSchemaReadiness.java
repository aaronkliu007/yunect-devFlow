package com.yunect.devflow.app;

import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

/** Checks migration history using the module's runtime account; never runs DDL. */
final class TenantModuleSchemaReadiness {
    private record Schema(String location, String history) {}
    private static final Map<String, Schema> SCHEMAS = Map.ofEntries(
            Map.entry("project", new Schema("project", "flyway_project_schema_history")),
            Map.entry("work-item", new Schema("workitem", "flyway_workitem_schema_history")),
            Map.entry("requirement", new Schema("requirement", "flyway_requirement_schema_history")),
            Map.entry("time", new Schema("time", "flyway_time_schema_history")),
            Map.entry("personal-workbench", new Schema("personal_tenant", "flyway_personal_tenant_history")),
            Map.entry("baseline", new Schema("baseline", "flyway_baseline_schema_history")),
            Map.entry("release", new Schema("release", "flyway_release_schema_history")),
            Map.entry("weekly", new Schema("weekly", "flyway_weekly_schema_history")),
            Map.entry("capacity", new Schema("capacity_tenant", "flyway_capacity_tenant_history")),
            Map.entry("test-management", new Schema("test_management", "flyway_test_management_history")),
            Map.entry("design-artifact", new Schema("design_artifact", "flyway_design_artifact_history")),
            Map.entry("attachments", new Schema("attachment", "flyway_attachment_history")),
            Map.entry("code-reference", new Schema("code_reference", "flyway_code_reference_history")));

    private TenantModuleSchemaReadiness() {}

    static void verify(String module, DataSource source) {
        var schema = SCHEMAS.get(module);
        if (schema == null) throw new IllegalArgumentException("unsupported tenant module: " + module);
        var flyway = Flyway.configure().dataSource(source).locations("classpath:db/migration/" + schema.location())
                .table(schema.history()).baselineOnMigrate(true).baselineVersion("0").load();
        var info = flyway.info();
        if (info.applied().length == 0 || info.pending().length != 0)
            throw new IllegalStateException("tenant module migrations are missing or pending: " + module);
        flyway.validate();
    }
}
