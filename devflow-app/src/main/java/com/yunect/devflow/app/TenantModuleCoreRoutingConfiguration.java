package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectGuestEligibility;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Partial core routing. The application startup guard remains in force until all routes are isolated. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "devflow.data-isolation", name = "mode", havingValue = "tenant-module")
class TenantModuleCoreRoutingConfiguration {
    @Bean
    @ConditionalOnExpression("'${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
    TenantScopedWeeklyServices tenantWeeklyServices(TenantModuleDataSources sources,ProjectAccessPort access,ProjectSubjectEligibilityPort eligibility,WorkItemQueryService items,com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService commands,ObjectProvider<com.yunect.devflow.workitem.api.InitialWorkItemCreationService> initial,ObjectProvider<com.yunect.devflow.test.api.TestExecutionMetricsPort> metrics,Environment env){
        var zone=java.time.ZoneId.of(env.getRequiredProperty("devflow.weekly.zone"));
        var capture=new com.yunect.devflow.weekly.api.WeeklySnapshotWindow(zone,java.time.LocalTime.parse(env.getRequiredProperty("devflow.weekly.capture.start")),java.time.Duration.parse(env.getRequiredProperty("devflow.weekly.capture.duration")));
        var generation=new com.yunect.devflow.weekly.api.WeeklySnapshotWindow(zone,java.time.LocalTime.parse(env.getRequiredProperty("devflow.weekly.generation.start")),java.time.Duration.parse(env.getRequiredProperty("devflow.weekly.generation.duration")));
        var creation=initial.getIfAvailable();return new TenantScopedWeeklyServices(sources,access,eligibility,items,commands,creation instanceof com.yunect.devflow.workitem.api.StandaloneInitialWorkItemCreationService planned?planned:null,java.time.Clock.systemUTC(),capture,generation,env.getProperty("devflow.weekly.metrics.test-executions.enabled",Boolean.class,false),metrics.getIfAvailable());
    }
    @Bean
    @ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true'")
    TenantScopedCapacitySnapshots tenantCapacitySnapshots(TenantModuleDataSources sources,ProjectAccessPort access,com.yunect.devflow.capacity.api.ProjectCapacityPlanPort plans,com.yunect.devflow.time.api.TimeEntryService time,Environment env){return new TenantScopedCapacitySnapshots(sources,access,plans,time,env);}
    @Bean
    @ConditionalOnProperty(prefix="devflow.modules.capacity",name="enabled",havingValue="true")
    TenantScopedProjectCapacityPlans tenantProjectCapacityPlans(TenantModuleDataSources sources,ProjectAccessPort access,ProjectSubjectEligibilityPort eligibility){return new TenantScopedProjectCapacityPlans(sources,access,eligibility);}
    @Bean
    @ConditionalOnExpression("'${devflow.modules.personal-workbench.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
    TenantScopedDeferredWork tenantDeferredWork(TenantModuleDataSources sources,ProjectAccessPort access,WorkItemQueryService items){return new TenantScopedDeferredWork(sources,access,items);}
    @Bean
    @ConditionalOnExpression("'${devflow.modules.attachments.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
    TenantScopedWorkItemAttachments tenantWorkItemAttachments(TenantModuleDataSources sources,ProjectAccessPort access,WorkItemQueryService workItems,Environment env){return new TenantScopedWorkItemAttachments(sources,access,workItems,env);}
    @Bean
    @ConditionalOnExpression("'${devflow.modules.attachments.enabled:false}' == 'true' && '${devflow.modules.test-management.enabled:false}' == 'true'")
    TenantScopedTestEvidence tenantTestEvidence(TenantModuleDataSources sources,ProjectAccessPort access,com.yunect.devflow.test.api.TestExecutionReadPort executions,Environment env){return new TenantScopedTestEvidence(sources,access,executions,env);}
    @Bean
    @ConditionalOnExpression("'${devflow.modules.attachments.enabled:false}' == 'true' && '${devflow.requirement.api.enabled:false}' == 'true'")
    TenantScopedRequirementAttachments tenantRequirementAttachments(TenantModuleDataSources sources,ProjectAccessPort access,RequirementReadPort requirements,Environment env){return new TenantScopedRequirementAttachments(sources,access,requirements,env);}
    @Bean
    @ConditionalOnProperty(prefix="devflow.modules.design-artifact",name="enabled",havingValue="true")
    TenantScopedDesignArtifacts tenantDesignArtifacts(TenantModuleDataSources sources,ProjectAccessPort access,RequirementReadPort requirements,ProjectSubjectEligibilityPort eligibility){return new TenantScopedDesignArtifacts(sources,access,requirements,eligibility);}
    @Bean
    @ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true'")
    TenantScopedGitLabEvents tenantGitLabEvents(TenantModuleDataSources sources,ProjectAccessPort access){return new TenantScopedGitLabEvents(sources,access);}
    @Bean
    @org.springframework.context.annotation.Primary
    @ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true'")
    TenantScopedGitLabBindings tenantGitLabBindings(TenantModuleDataSources sources,ProjectAccessPort access){return new TenantScopedGitLabBindings(sources,access);}
    @Bean
    @ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
    TenantScopedBusinessCodeLinks tenantBusinessCodeLinks(TenantModuleDataSources sources) { return new TenantScopedBusinessCodeLinks(sources); }
    @Bean
    @ConditionalOnProperty(prefix="devflow.modules.code-reference",name="enabled",havingValue="true")
    TenantScopedProjectRepositories tenantProjectRepositories(TenantModuleDataSources sources,ProjectAccessPort access){return new TenantScopedProjectRepositories(sources,access);}
    @Bean
    @ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
    TenantScopedCodeReferences tenantCodeReferences(TenantModuleDataSources sources,ProjectAccessPort access,WorkItemQueryService items){return new TenantScopedCodeReferences(sources,access,items);}
    @Bean
    @org.springframework.context.annotation.Primary
    @ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true'")
    TenantScopedGitLabPipelineQuery tenantGitLabPipelineQuery(TenantModuleDataSources sources,ProjectAccessPort access){return new TenantScopedGitLabPipelineQuery(sources,access);}
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(TenantModuleDataSources.class)
    TenantModuleResourcePools tenantModuleResourcePools(Environment environment) {
        return TenantModuleResourcePools.open(environment);
    }

    @Bean
    @ConditionalOnMissingBean(TenantModuleDataSources.class)
    TenantModuleDataSources tenantModuleDataSources(TenantModuleResourcePools pools, javax.sql.DataSource control, Environment environment) {
        MySqlTenantResourceValidator.validateControl(control, pools.sources().resourcesForMigration());
        var resources = pools.sources().resourcesForMigration();
        var required = TenantResourceCoverage.validate(control, resources.keySet(), environment);
        for (var key : required) {
            try {
                TenantModuleSchemaReadiness.verify(key.module(), resources.get(key));
            } catch (RuntimeException failure) {
                throw new IllegalStateException("tenant module schema not ready: tenant=" + key.tenant().value()
                        + " module=" + key.module(), failure);
            }
        }
        return pools.sources();
    }

    @Bean
    TenantScopedProjectGuestAccess tenantProjectGuests(TenantModuleDataSources sources, TenantRegistryPort tenants, TenantMembershipPort memberships) {
        return new TenantScopedProjectGuestAccess(sources, tenants, memberships);
    }

    @Bean
    TenantScopedProjectAccess tenantProjectAccess(TenantModuleDataSources sources, TenantRegistryPort tenants, TenantMembershipPort memberships) {
        return new TenantScopedProjectAccess(sources, tenants, memberships, source -> new JdbcProjectGuestEligibility(source, tenants, memberships));
    }

    @Bean
    TenantScopedProjectSubjectEligibility tenantProjectEligibility(TenantModuleDataSources sources, TenantRegistryPort tenants, TenantMembershipPort memberships) {
        return new TenantScopedProjectSubjectEligibility(sources, tenants, memberships, source -> new JdbcProjectGuestEligibility(source, tenants, memberships));
    }

    @Bean
    TenantScopedProjectDirectory tenantProjectDirectory(TenantModuleDataSources sources, TenantRegistryPort tenants, TenantMembershipPort memberships, TenantAdministrationPort administrators) {
        return new TenantScopedProjectDirectory(sources, tenants, memberships, administrators, source -> new JdbcProjectGuestEligibility(source, tenants, memberships));
    }

    @Bean
    TenantScopedProjectHierarchy tenantProjectHierarchy(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedProjectHierarchy(sources, access);
    }

    @Bean
    TenantScopedProjectInvitations tenantProjectInvitations(TenantModuleDataSources sources, TenantRegistryPort tenants, TenantMembershipPort memberships) {
        return new TenantScopedProjectInvitations(sources, tenants, memberships, source -> new JdbcProjectGuestEligibility(source, tenants, memberships));
    }

    @Bean
    TenantScopedProjectIterationService tenantProjectIterations(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedProjectIterationService(sources, access);
    }

    @Bean
    TenantScopedProjectMilestoneService tenantProjectMilestones(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedProjectMilestoneService(sources, access);
    }

    @Bean
    TenantScopedProjectReleaseVersionService tenantProjectVersions(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedProjectReleaseVersionService(sources, access);
    }

    @Bean
    TenantScopedMilestoneVersion tenantMilestoneVersions(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectMilestoneReadPort milestones, ProjectReleaseVersionReadPort versions) {
        return new TenantScopedMilestoneVersion(sources, access, milestones, versions);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemQueryService tenantWorkItemQueries(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedWorkItemQueryService(sources, access);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemWorkflowService tenantWorkItemWorkflow(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedWorkItemWorkflowService(sources, access);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemCustomFields tenantWorkItemCustomFields(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedWorkItemCustomFields(sources, access);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemAcknowledgementService tenantWorkItemAcknowledgements(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedWorkItemAcknowledgementService(sources, access);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemReturnService tenantWorkItemReturns(TenantModuleDataSources sources, ProjectAccessPort access, ProjectSubjectEligibilityPort eligibility) {
        return new TenantScopedWorkItemReturnService(sources, access, eligibility);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemHierarchyService tenantWorkItemHierarchy(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectSubjectEligibilityPort eligibility, WorkItemQueryService items) {
        return new TenantScopedWorkItemHierarchyService(sources, access, eligibility, items);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemDependencyService tenantWorkItemDependencies(TenantModuleDataSources sources, ProjectAccessPort access, WorkItemQueryService items) {
        return new TenantScopedWorkItemDependencyService(sources, access, items);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemIterationService tenantWorkItemIterations(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectIterationService iterations, WorkItemQueryService items) {
        return new TenantScopedWorkItemIterationService(sources, access, iterations, items);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemMilestoneService tenantWorkItemMilestones(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectMilestoneReadPort milestones, WorkItemQueryService items) {
        return new TenantScopedWorkItemMilestoneService(sources, access, milestones, items);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemTargetVersionService tenantWorkItemVersions(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectReleaseVersionReadPort versions, WorkItemQueryService items) {
        return new TenantScopedWorkItemTargetVersionService(sources, access, versions, items);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.work-item", name = "enabled", havingValue = "true", matchIfMissing = true)
    TenantScopedWorkItemCommandService tenantWorkItemCommands(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectSubjectEligibilityPort eligibility, ObjectProvider<RequirementReadPort> requirements) {
        return new TenantScopedWorkItemCommandService(sources, access, eligibility, (actor, project, id, version) -> {
            var port = requirements.getIfAvailable();
            if (port == null) throw new IllegalArgumentException("requirement module unavailable");
            port.getVersion(actor, project, id, version);
        });
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.requirement", name = "enabled", havingValue = "true")
    TenantScopedRequirementService tenantRequirements(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedRequirementService(sources, access);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && ('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true')")
    TenantScopedRequirementCriteria tenantRequirementCriteria(TenantModuleDataSources sources, ProjectAccessPort access, RequirementReadPort requirements) {
        return new TenantScopedRequirementCriteria(sources, access, requirements);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && ('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true')")
    TenantScopedRequirementLifecycle tenantRequirementLifecycle(TenantModuleDataSources sources, ProjectAccessPort access, RequirementReadPort requirements) {
        return new TenantScopedRequirementLifecycle(sources, access, requirements);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && '${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
    TenantScopedRequirementTargetVersionService tenantRequirementVersions(TenantModuleDataSources sources, ProjectAccessPort access,
            RequirementReadPort requirements, ProjectReleaseVersionReadPort versions) {
        return new TenantScopedRequirementTargetVersionService(sources, access, requirements, versions);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && '${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
    TenantScopedRequirementMilestoneService tenantRequirementMilestones(TenantModuleDataSources sources, ProjectAccessPort access,
            RequirementReadPort requirements, ProjectMilestoneReadPort milestones) {
        return new TenantScopedRequirementMilestoneService(sources, access, requirements, milestones);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && '${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
    TenantScopedRequirementIterationService tenantRequirementIterations(TenantModuleDataSources sources, ProjectAccessPort access,
            RequirementReadPort requirements, ProjectIterationService iterations) {
        return new TenantScopedRequirementIterationService(sources, access, requirements, iterations);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && ('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true')")
    TenantScopedRequirementHierarchy tenantRequirementHierarchy(TenantModuleDataSources sources, ProjectAccessPort access, RequirementReadPort requirements) {
        return new TenantScopedRequirementHierarchy(sources, access, requirements);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && ('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true')")
    TenantScopedRequirementExcelImport tenantRequirementExcelImport(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedRequirementExcelImport(sources, access);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && ('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true')")
    TenantScopedRequirementAcceptanceOwners tenantRequirementAcceptanceOwners(TenantModuleDataSources sources, ProjectAccessPort access,
            RequirementReadPort requirements, ProjectSubjectEligibilityPort eligibility) {
        return new TenantScopedRequirementAcceptanceOwners(sources, access, requirements, eligibility);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.baseline.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
    TenantScopedProjectBaseline tenantProjectBaseline(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedProjectBaseline(sources,access);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.requirement.enabled:false}' == 'true' && '${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.modules.baseline.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
    TenantScopedRequirementChanges tenantRequirementChanges(TenantModuleDataSources sources, ProjectAccessPort access, RequirementReadPort requirements) {
        return new TenantScopedRequirementChanges(sources,access,requirements);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.test-management", name = "enabled", havingValue = "true")
    TenantScopedTestManagement tenantTestManagement(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectSubjectEligibilityPort eligibility, ObjectProvider<RequirementReadPort> requirements) {
        return new TenantScopedTestManagement(sources, access, eligibility, requirements);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.test-management.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
    TenantScopedTestExecutionDefects tenantTestExecutionDefects(TenantModuleDataSources sources, ProjectAccessPort access,
            WorkItemQueryService workItems) {
        return new TenantScopedTestExecutionDefects(sources, access, workItems);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.time", name = "enabled", havingValue = "true")
    TenantScopedTimeEntryService tenantTimeEntries(TenantModuleDataSources sources, ProjectAccessPort access, WorkItemQueryService workItems) {
        return new TenantScopedTimeEntryService(sources, access, workItems);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.time", name = "enabled", havingValue = "true")
    TenantScopedTimeApproval tenantTimeApprovals(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedTimeApproval(sources, access);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.time", name = "enabled", havingValue = "true")
    TenantScopedTimePeriodLock tenantTimePeriodLocks(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedTimePeriodLock(sources, access);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.time", name = "enabled", havingValue = "true")
    TenantScopedTimeActivityDirectory tenantTimeActivities(TenantModuleDataSources sources, ProjectAccessPort access) {
        return new TenantScopedTimeActivityDirectory(sources, access);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.release.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
    TenantScopedReleaseReviews tenantReleaseReviews(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectReleaseVersionReadPort versions) {
        return new TenantScopedReleaseReviews(sources, access, versions);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.release.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
    TenantScopedReleaseAssignments tenantReleaseAssignments(TenantModuleDataSources sources, ProjectAccessPort access,
            ProjectReleaseVersionReadPort versions, ProjectSubjectEligibilityPort eligibility) {
        return new TenantScopedReleaseAssignments(sources, access, versions, eligibility);
    }
}
