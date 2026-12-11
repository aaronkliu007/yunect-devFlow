package com.yunect.devflow.app;

import java.io.PrintStream;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;

/** Explicit module-schema migration; this does not enable isolated application startup. */
final class TenantModuleSchemaMigration {
    private static final Set<String> SUPPORTED=Set.of("project","work-item","requirement","time","personal-workbench","baseline","release","weekly","capacity","test-management","design-artifact","attachments","code-reference","ai-runtime");
    private TenantModuleSchemaMigration() { }
    static void run(Environment environment,PrintStream output) {
        Objects.requireNonNull(environment);Objects.requireNonNull(output);
        if(!"tenant-module".equals(environment.getProperty("devflow.data-isolation.mode")))throw new IllegalArgumentException("tenant-module mode is required for module migration");
        try(var pools=TenantModuleResourcePools.open(environment,"devflow.migration")) {
            if (environment.getProperty("devflow.migration.verify-runtime-targets", Boolean.class, false)) {
                try (var runtime = TenantModuleResourcePools.open(environment)) {
                    verifyTargets(pools.sources().resourcesForMigration(), runtime.sources().resourcesForMigration());
                }
                output.println("Migration targets match configured runtime databases.");
            } else output.println("Runtime database targets were not checked.");
            migrate(pools.sources(),output);
        }
    }
    private record DatabaseIdentity(String server, String schema) {}
    static void verifyTargets(Map<TenantModuleDataSources.Key, ? extends DataSource> migration,
                              Map<TenantModuleDataSources.Key, ? extends DataSource> runtime) {
        for (var entry : migration.entrySet()) {
            var target = runtime.get(entry.getKey());
            if (target == null || !identity(entry.getValue()).equals(identity(target)))
                throw new IllegalStateException("migration and runtime database mismatch: tenant="
                        + entry.getKey().tenant().value() + " module=" + entry.getKey().module());
        }
    }
    private static DatabaseIdentity identity(DataSource source) {
        try (var connection=source.getConnection(); var statement=connection.createStatement();
             var result=statement.executeQuery("SELECT @@server_uuid, DATABASE()")) {
            if (!result.next()) throw new IllegalStateException("database identity unavailable");
            var server=result.getString(1); var schema=result.getString(2);
            if (server==null || server.isBlank() || schema==null || schema.isBlank() || result.next())
                throw new IllegalStateException("database identity unavailable");
            return new DatabaseIdentity(server,schema);
        } catch (java.sql.SQLException failure) {
            throw new IllegalStateException("unable to verify migration target identity",failure);
        }
    }
    static void migrate(TenantModuleDataSources sources,PrintStream output) {
        Objects.requireNonNull(sources);Objects.requireNonNull(output);
        var entries=sources.resourcesForMigration().entrySet().stream().sorted(Comparator.comparing((Map.Entry<TenantModuleDataSources.Key,DataSource> e)->e.getKey().tenant().value()).thenComparing(e->e.getKey().module())).toList();
        if(entries.isEmpty() || entries.stream().anyMatch(entry->!SUPPORTED.contains(entry.getKey().module())))throw new IllegalArgumentException("unsupported tenant module migration resource");
        for(var entry:entries){apply(entry.getKey().module(),entry.getValue());output.println("Migrated tenant="+entry.getKey().tenant().value()+" module="+entry.getKey().module());}
        output.println("Module schema migrations completed; isolated application startup remains guarded.");
    }
    private static void apply(String module,DataSource source) {
        switch(module) {
            case "project" -> com.yunect.devflow.project.internal.ProjectSchemaMigrator.migrate(source);
            case "work-item" -> com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator.migrate(source);
            case "requirement" -> com.yunect.devflow.requirement.internal.RequirementSchemaMigrator.migrate(source);
            case "time" -> com.yunect.devflow.time.internal.TimeSchemaMigrator.migrate(source);
            case "personal-workbench" -> com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrateTenant(source);
            case "baseline" -> com.yunect.devflow.baseline.internal.BaselineSchemaMigrator.migrate(source);
            case "release" -> com.yunect.devflow.release.internal.ReleaseSchemaMigrator.migrate(source);
            case "weekly" -> com.yunect.devflow.weekly.internal.WeeklySchemaMigrator.migrate(source);
            case "capacity" -> com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrateTenant(source);
            case "test-management" -> com.yunect.devflow.test.internal.TestManagementSchemaMigrator.migrate(source);
            case "design-artifact" -> com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator.migrate(source);
            case "attachments" -> com.yunect.devflow.attachment.internal.AttachmentSchemaMigrator.migrate(source);
            case "code-reference" -> com.yunect.devflow.code.internal.CodeReferenceSchemaMigrator.migrate(source);
            case "ai-runtime" -> com.yunect.devflow.ai.internal.AiSchemaMigrator.migrate(source);
            default -> throw new IllegalArgumentException("unsupported tenant module");
        }
    }
}
