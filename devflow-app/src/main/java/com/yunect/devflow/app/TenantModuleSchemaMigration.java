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
        try(var pools=TenantModuleResourcePools.open(environment,"devflow.migration")) { migrate(pools.sources(),output); }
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
            case "personal-workbench" -> com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrate(source);
            case "baseline" -> com.yunect.devflow.baseline.internal.BaselineSchemaMigrator.migrate(source);
            case "release" -> com.yunect.devflow.release.internal.ReleaseSchemaMigrator.migrate(source);
            case "weekly" -> com.yunect.devflow.weekly.internal.WeeklySchemaMigrator.migrate(source);
            case "capacity" -> com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(source);
            case "test-management" -> com.yunect.devflow.test.internal.TestManagementSchemaMigrator.migrate(source);
            case "design-artifact" -> com.yunect.devflow.design.internal.DesignArtifactSchemaMigrator.migrate(source);
            case "attachments" -> com.yunect.devflow.attachment.internal.AttachmentSchemaMigrator.migrate(source);
            case "code-reference" -> com.yunect.devflow.code.internal.CodeReferenceSchemaMigrator.migrate(source);
            case "ai-runtime" -> com.yunect.devflow.ai.internal.AiSchemaMigrator.migrate(source);
            default -> throw new IllegalArgumentException("unsupported tenant module");
        }
    }
}
