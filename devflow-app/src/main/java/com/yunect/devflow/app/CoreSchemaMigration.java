package com.yunect.devflow.app;

import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator;
import com.yunect.devflow.requirement.internal.RequirementSchemaMigrator;
import com.yunect.devflow.time.internal.TimeSchemaMigrator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Explicit migration command for the current shared-database core modules. */
final class CoreSchemaMigration {
    private static final List<String> SUPPORTED = List.of("core", "requirement", "time", "personal-workbench",
            "baseline", "release", "weekly", "capacity", "test-management", "design-artifact", "attachments", "code-reference", "ai-runtime", "local-auth");
    private CoreSchemaMigration() {}

    static void run(Map<String, String> environment) {
        run(environment, List.of("core"));
    }

    static void run(Map<String, String> environment, List<String> modules) {
        Objects.requireNonNull(environment, "environment is required");
        var selection = parseModules(String.join(",", modules));
        if (!"shared".equals(environment.getOrDefault("DEVFLOW_DATA_ISOLATION_MODE", "shared")))
            throw new IllegalStateException("core migration only supports shared data isolation mode");
        var url = required(environment, "SPRING_DATASOURCE_URL");
        if (!url.startsWith("jdbc:mysql://")) throw new IllegalArgumentException("a MySQL JDBC URL is required");
        var source = new DriverManagerDataSource(url, required(environment, "SPRING_DATASOURCE_USERNAME"),
                required(environment, "SPRING_DATASOURCE_PASSWORD"));
        migrate(source, selection);
    }

    private static String required(Map<String, String> environment, String key) {
        String value = environment.get(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(key + " is required");
        return value;
    }

    static void migrate(DataSource source) {
        migrate(source, List.of("core"));
    }

    static List<String> parseModules(String input) {
        if (input == null || input.isBlank()) throw new IllegalArgumentException("migration modules are required");
        var modules = List.of(input.split(",", -1));
        if (!modules.contains("core") || modules.stream().anyMatch(name -> !SUPPORTED.contains(name))
                || new java.util.HashSet<>(modules).size() != modules.size())
            throw new IllegalArgumentException("invalid migration modules");
        return modules;
    }

    static void migrate(DataSource source, List<String> modules) {
        Objects.requireNonNull(source, "data source is required");
        var selection = parseModules(String.join(",", modules));
        TenantSchemaMigrator.migrate(source);
        ProjectSchemaMigrator.migrate(source);
        WorkItemSchemaMigrator.migrate(source);
        if (selection.contains("local-auth")) com.yunect.devflow.security.local.LocalAccountSchema.migrate(source);
        if (selection.contains("requirement")) RequirementSchemaMigrator.migrate(source);
        if (selection.contains("time")) TimeSchemaMigrator.migrate(source);
        if (selection.contains("personal-workbench")) com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrate(source);
        if (selection.contains("baseline")) com.yunect.devflow.baseline.internal.BaselineSchemaMigrator.migrate(source);
        if (selection.contains("release")) com.yunect.devflow.release.internal.ReleaseSchemaMigrator.migrate(source);
        if (selection.contains("weekly")) com.yunect.devflow.weekly.internal.WeeklySchemaMigrator.migrate(source);
        if (selection.contains("capacity")) com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(source);
        if (selection.contains("test-management")) com.yunect.devflow.test.internal.TestManagementSchemaMigrator.migrate(source);
        if (selection.contains("design-artifact")) com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator.migrate(source);
        if (selection.contains("attachments")) com.yunect.devflow.attachment.internal.AttachmentSchemaMigrator.migrate(source);
        if (selection.contains("code-reference")) com.yunect.devflow.code.internal.CodeReferenceSchemaMigrator.migrate(source);
        if (selection.contains("ai-runtime")) com.yunect.devflow.ai.internal.AiSchemaMigrator.migrate(source);
    }
}
