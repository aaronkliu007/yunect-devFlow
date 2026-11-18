package com.yunect.devflow.app;

import com.yunect.devflow.module.api.ApiVersion;
import com.yunect.devflow.module.api.AssemblyPlan;
import com.yunect.devflow.module.api.ModuleAssemblyValidator;
import com.yunect.devflow.module.api.ModuleDescriptor;
import com.yunect.devflow.module.api.ModuleRequirement;
import com.yunect.devflow.module.api.ModuleRole;
import com.yunect.devflow.module.api.ModuleSelection;
import com.yunect.devflow.module.api.ProductAssemblyPlanner;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.security.api.TenantBoundaryGuard;
import com.yunect.devflow.tenant.internal.JdbcTenantRegistryRepository;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import com.yunect.devflow.workitem.internal.InMemoryWorkItemCommandService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.util.List;
import java.util.Set;

@Configuration(proxyBeanMethods = false)
public class DevFlowCoreConfiguration {

    @Bean
    ModuleAssemblyValidator moduleAssemblyValidator() {
        return new ModuleAssemblyValidator();
    }

    @Bean
    ProductAssemblyPlanner productAssemblyPlanner(ModuleAssemblyValidator validator) {
        return new ProductAssemblyPlanner(validator);
    }

    @Bean
    AssemblyPlan assemblyPlan(ProductAssemblyPlanner planner, Environment environment) {
        return planner.plan(moduleSelections(environment));
    }

    @Bean
    AssemblyStatus assemblyStatus(AssemblyPlan plan) {
        return new AssemblyStatus("1.0.0-SNAPSHOT", plan.startupOrder());
    }

    @Bean
    TenantBoundaryGuard tenantBoundaryGuard() {
        return new TenantBoundaryGuard();
    }

    @Bean
    InMemoryProjectAccessService projectAccessService(TenantBoundaryGuard tenantBoundaryGuard) {
        return new InMemoryProjectAccessService(tenantBoundaryGuard);
    }

    @Bean
    InMemoryWorkItemCommandService workItemCommandService(InMemoryProjectAccessService projectAccessService) {
        return new InMemoryWorkItemCommandService(projectAccessService);
    }

    @Bean
    JdbcTenantRegistryRepository tenantRegistry(DataSource dataSource) {
        TenantSchemaMigrator.migrate(dataSource);
        return new JdbcTenantRegistryRepository(dataSource);
    }

    private static List<ModuleSelection> moduleSelections(Environment environment) {
        var moduleManagement = selection(
                module("module-management"),
                ModuleRole.FOUNDATION,
                enabled(environment, "module-management"));
        var security = selection(
                module("security", requires("module-management")),
                ModuleRole.FOUNDATION,
                enabled(environment, "security"));
        var tenant = selection(
                module("tenant", requires("security")),
                ModuleRole.FOUNDATION,
                enabled(environment, "tenant"));
        var project = selection(
                module("project", requires("security"), requires("tenant")),
                ModuleRole.BUSINESS,
                enabled(environment, "project"));
        var workItem = selection(
                module("work-item", requires("project")),
                ModuleRole.BUSINESS,
                enabled(environment, "work-item"));
        return List.of(moduleManagement, security, tenant, project, workItem);
    }

    private static boolean enabled(Environment environment, String moduleId) {
        return environment.getProperty(
                "devflow.modules.%s.enabled".formatted(moduleId),
                Boolean.class,
                true);
    }

    private static ModuleSelection selection(
            ModuleDescriptor descriptor,
            ModuleRole role,
            boolean enabled) {
        return new ModuleSelection(descriptor, role, enabled);
    }

    private static ModuleDescriptor module(String id, ModuleRequirement... requirements) {
        return new ModuleDescriptor(id, new ApiVersion(1, 0, 0), Set.of(requirements));
    }

    private static ModuleRequirement requires(String moduleId) {
        return new ModuleRequirement(moduleId, 1);
    }
}
