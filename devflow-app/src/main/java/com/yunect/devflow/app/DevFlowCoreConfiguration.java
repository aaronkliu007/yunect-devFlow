package com.yunect.devflow.app;

import com.yunect.devflow.ai.api.SourceAccessPort;
import com.yunect.devflow.ai.api.SourceContent;
import com.yunect.devflow.ai.api.SourceContentPort;
import com.yunect.devflow.ai.internal.AiRunService;
import com.yunect.devflow.ai.internal.AiSchemaMigrator;
import com.yunect.devflow.ai.internal.JdbcAiRunStore;
import com.yunect.devflow.module.api.ApiVersion;
import com.yunect.devflow.module.api.AssemblyPlan;
import com.yunect.devflow.module.api.ModuleAssemblyValidator;
import com.yunect.devflow.module.api.ModuleDescriptor;
import com.yunect.devflow.module.api.ModuleRequirement;
import com.yunect.devflow.module.api.ModuleRole;
import com.yunect.devflow.module.api.ModuleSelection;
import com.yunect.devflow.module.api.ProductAssemblyPlanner;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectSubjectEligibilityPort;
import com.yunect.devflow.project.internal.InMemoryProjectAccessService;
import com.yunect.devflow.project.internal.JdbcProjectAccessService;
import com.yunect.devflow.project.internal.JdbcProjectDirectory;
import com.yunect.devflow.project.internal.JdbcProjectGuestEligibility;
import com.yunect.devflow.project.internal.JdbcProjectInvitationService;
import com.yunect.devflow.project.internal.ProjectSchemaMigrator;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.requirement.internal.JdbcRequirementStore;
import com.yunect.devflow.requirement.internal.RequirementSchemaMigrator;
import com.yunect.devflow.requirement.internal.RequirementService;
import com.yunect.devflow.security.api.TenantBoundaryGuard;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.internal.JdbcTenantAdministrator;
import com.yunect.devflow.tenant.internal.JdbcTenantMembershipRepository;
import com.yunect.devflow.tenant.internal.JdbcTenantRegistryRepository;
import com.yunect.devflow.tenant.internal.TenantSchemaMigrator;
import com.yunect.devflow.test.internal.TestManagementSchemaMigrator;
import com.yunect.devflow.test.internal.TestManagementService;
import com.yunect.devflow.time.internal.JdbcTimeEntryService;
import com.yunect.devflow.time.internal.TimeSchemaMigrator;
import com.yunect.devflow.workitem.api.InitialWorkItemCreationService;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import com.yunect.devflow.workitem.internal.InMemoryWorkItemCommandService;
import com.yunect.devflow.workitem.internal.JdbcWorkItemService;
import com.yunect.devflow.workitem.internal.WorkItemSchemaMigrator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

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
        for (var module : List.of("project", "work-item", "requirement")) {
            var apiFlag="devflow."+module+".api.enabled";
            var moduleFlag="devflow.modules."+module+".enabled";
            boolean defaultModule=!"requirement".equals(module);
            if (environment.getProperty(apiFlag, Boolean.class, false)
                    && !environment.getProperty(moduleFlag, Boolean.class, defaultModule))
                throw new IllegalStateException(apiFlag+" requires "+moduleFlag+"=true");
        }
        if ("tenant-module".equals(environment.getProperty("devflow.data-isolation.mode", "shared"))
                && environment.getProperty("devflow.modules.ai-runtime.enabled", Boolean.class, false)) {
            org.slf4j.LoggerFactory.getLogger(DevFlowCoreConfiguration.class)
                    .warn("AI runtime disabled: tenant-isolated AI storage is not yet available");
        }
        return planner.plan(moduleSelections(environment));
    }

    @Bean
    AssemblyStatus assemblyStatus(
            AssemblyPlan plan,
            Environment environment,
            ObjectProvider<InitialWorkItemCreationService> initialCreation) {
        var capabilities = new java.util.ArrayList<String>();
        if (MsgFlowConfiguredCondition.usable(environment)) capabilities.add("msgflow-discussion-source");
        else if (!"false".equalsIgnoreCase(environment.getProperty("devflow.msgflow.open-api.enabled", "false")))
            org.slf4j.LoggerFactory.getLogger(DevFlowCoreConfiguration.class).warn("msgFlow integration is unavailable due to configuration or missing modules; core functions remain available");
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false))
            capabilities.add("personal-create-project-permissions");
        if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                && initialCreation.getIfAvailable()
                        instanceof com.yunect.devflow.workitem.api.StandaloneInitialWorkItemCreationService) {
            capabilities.add("standalone-work-item-initial-plan");
            capabilities.add("standalone-work-item-initial-priority");
        }
        if (environment.getProperty("devflow.api.enabled", Boolean.class, false)
                && plan.startupOrder().contains("ai-runtime")) capabilities.add("ai-workflow");
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false))
            capabilities.add("public-object-numbers");
        if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)) {
            capabilities.add("work-item-api");
            if ("database".equals(environment.getProperty("devflow.authorization.mode"))) { capabilities.add("defect-severity"); capabilities.add("defect-initial-severity"); capabilities.add("defect-severity-summary"); }
            capabilities.add("work-item-resume-reason");
            capabilities.add("work-item-status-retry");
            capabilities.add("work-item-planned-list");
            capabilities.add("work-item-export");
            capabilities.add("work-item-priority-filter");
            capabilities.add("work-item-due-date-filter");
            capabilities.add("work-item-status-summary");
            capabilities.add("work-item-status-summary-v2");
            capabilities.add("work-item-unknown-status-details");
            capabilities.add("work-item-unknown-status-repair");
            capabilities.add("work-item-planned-date-summary");
            capabilities.add("work-item-planned-date-details");
            capabilities.add("work-item-planned-date-plans");
            capabilities.add("project-status-activity");
            capabilities.add("personal-unfinished-work-page");
            capabilities.add("personal-unfinished-work-plan-page");
            capabilities.add("work-item-estimate");
            capabilities.add("defect-verification");
            capabilities.add("work-item-hierarchy");
            capabilities.add("work-item-dependencies");
            capabilities.add("work-item-child-initial-plan");
            capabilities.add("work-item-child-initial-priority");
            capabilities.add("work-item-child-receipt");
        }
        if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.work-item.enabled", Boolean.class, true)
                && "database".equals(environment.getProperty("devflow.authorization.mode", "memory"))) {
            capabilities.add("work-item-custom-fields");
            capabilities.add("work-item-custom-field-filter");
            capabilities.add("work-item-custom-field-export");
            capabilities.add("work-item-workflow-configuration");
            capabilities.add("work-item-workflow-history-page");
        }
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)) {
            capabilities.add("project-directory");
            capabilities.add("project-versions");
            capabilities.add("project-milestones");
            capabilities.add("project-milestones-page");
            capabilities.add("project-milestones-filter");
            capabilities.add("project-milestones-search");
            capabilities.add("project-iterations");
        }
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && "database".equals(environment.getProperty("devflow.authorization.mode")))
            capabilities.add("milestone-version-link");
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && "database".equals(environment.getProperty("devflow.authorization.mode", "memory")))
            capabilities.add("project-hierarchy");
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.work-item.enabled", Boolean.class, true)
                && "database".equals(environment.getProperty("devflow.authorization.mode"))) {
            capabilities.add("work-item-return");
            capabilities.add("work-item-return-handoff-details");
            capabilities.add("work-item-transfer");
            capabilities.add("work-item-acknowledgement");
            capabilities.add("work-item-acknowledgement-history");
            capabilities.add("personal-portfolio-acknowledgement");
            capabilities.add("work-item-acknowledgement-auto-due");
        }
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)) {
            capabilities.add("personal-portfolio");
            capabilities.add("personal-portfolio-server");
            capabilities.add("personal-portfolio-batches");
            capabilities.add("personal-portfolio-iteration");
            capabilities.add("personal-work-dependency-summary");
        }
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                        || environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)
                        || environment.getProperty("devflow.modules.test-management.enabled", Boolean.class, false)
                        || environment.getProperty("devflow.modules.design-artifact.enabled", Boolean.class, false))) {
            capabilities.add("personal-search");
            capabilities.add("personal-search-project-batches");
            capabilities.add("personal-search-project-revalidation");
            if ("database".equals(environment.getProperty("devflow.authorization.mode", "memory")))
                capabilities.add("personal-search-descendant-batches");
            capabilities.add("personal-search-project-choice-batches");
            capabilities.add("personal-search-project-choice-query");
            capabilities.add("personal-search-kind-filter");
            capabilities.add("personal-search-project-filter");
            if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)) {
                capabilities.add("personal-search-work-item-types");
                capabilities.add("personal-search-assigned-to-me");
            }
        }
        if (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)) {
            capabilities.add("requirement-api");
            capabilities.add("requirement-export");
            capabilities.add("requirement-hierarchy");
            capabilities.add("requirement-lifecycle");
            capabilities.add("requirement-status-summary");
            capabilities.add("requirement-status-activity");
            capabilities.add("requirement-unknown-filter");
            capabilities.add("requirement-acceptance-criteria");
            capabilities.add("requirement-acceptance-owner");
            capabilities.add("requirement-excel-import");
            capabilities.add("requirement-excel-update");
        }
        if (environment.getProperty("devflow.modules.design-artifact.enabled", Boolean.class, false)) {
            capabilities.add("design-artifact-api");
            if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false))
                capabilities.add("personal-design-reviews");
                capabilities.add("personal-design-review-results");
                capabilities.add("personal-design-review-disposition");
        }
        if (environment.getProperty("devflow.modules.attachments.enabled", Boolean.class, false)) {
            if (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false))
                capabilities.add("requirement-attachments");
            if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false))
                capabilities.add("work-item-attachments");
        }
        if (environment.getProperty("devflow.modules.personal-workbench.enabled", Boolean.class, false)) {
            capabilities.add("personal-workbench-settings");
            capabilities.add("personal-workbench-search-widget");
            capabilities.add("personal-workbench-metrics-widget");
            if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)) {
                capabilities.add("personal-recent-projects");
                capabilities.add("personal-recent-projects-remove");
                if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)) {
                    capabilities.add("personal-deferred-work");
                    capabilities.add("personal-deferred-resume-date");
                    capabilities.add("personal-work-order");
                    capabilities.add("personal-saved-views");
                    capabilities.add("personal-saved-views-iteration");
                    capabilities.add("personal-saved-views-upcoming");
                    capabilities.add("personal-saved-views-focus");
                    capabilities.add("personal-saved-views-dependency");
                    if ("database".equals(environment.getProperty("devflow.authorization.mode")))
                        capabilities.add("personal-saved-views-severity");
                    if ("database".equals(environment.getProperty("devflow.authorization.mode", "memory")))
                        capabilities.add("personal-saved-views-hierarchy");
                    if ("database".equals(environment.getProperty("devflow.authorization.mode"))
                            && environment.getProperty("devflow.modules.work-item.enabled", Boolean.class, true))
                        capabilities.add("personal-saved-views-acknowledgement");
                }
            }
        }
        if (environment.getProperty("devflow.modules.code-reference.enabled", Boolean.class, false)
                && environment.getProperty("devflow.project.api.enabled", Boolean.class, false)) {
            capabilities.add("project-repository-catalog");
            capabilities.add("project-repository-search");
            capabilities.add("project-repository-history");
            capabilities.add("project-business-code-references");
            capabilities.add("business-code-link-revocation");
            capabilities.add("business-code-api");
            if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)) {
                capabilities.add("code-reference-api");
                capabilities.add("project-code-references");
            }
        }
        if (environment.getProperty("devflow.modules.code-reference.enabled", Boolean.class, false)
                && environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.gitlab.webhook.enabled", Boolean.class, false)) {
            capabilities.add("project-gitlab-webhook");
            capabilities.add("project-gitlab-events");
            if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false))
                capabilities.add("project-gitlab-event-link");
            capabilities.add("gitlab-reference-candidates");
            capabilities.add("gitlab-reference-reextract");
            capabilities.add("gitlab-auto-link-status");
            capabilities.add("gitlab-auto-link-readiness");
            if (environment.getProperty("devflow.gitlab.backfill.enabled", Boolean.class, false))
                capabilities.add("gitlab-push-backfill");
            if (environment.getProperty("devflow.gitlab.auto-link.enabled", Boolean.class, false))
                capabilities.add("gitlab-auto-link-configured");
        }
        if (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.test-management.enabled", Boolean.class, false)) {
            capabilities.add("requirement-test-cases");
            capabilities.add("requirement-test-case-summary");
        }
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.weekly.enabled", Boolean.class, false)) {
            capabilities.add("weekly-report");
            if (initialCreation.getIfAvailable()
                    instanceof com.yunect.devflow.workitem.api.StandaloneInitialWorkItemCreationService)
                capabilities.add("weekly-action-initial-plan");
        }
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.release.enabled", Boolean.class, false)) {
            capabilities.add("release-review");
            capabilities.add("release-review-assignment");
        }
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.baseline.enabled", Boolean.class, false)) {
            capabilities.add("project-baseline");
            capabilities.add("delivery-baseline-overview");
            if (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)) {
                capabilities.add("requirement-change-baseline");
                capabilities.add("baseline-ledger-requirement-trace");
            }
        }
        if (environment.getProperty("devflow.modules.capacity.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.time.enabled", Boolean.class, false)
                && environment.getProperty("devflow.project.api.enabled", Boolean.class, false)) {
            capabilities.add("personal-capacity-facts");
            capabilities.add("personal-capacity-records");
            capabilities.add("project-capacity-plans");
            capabilities.add("project-capacity-comparison");
            capabilities.add("personal-capacity-plans");
        }
        if (environment.getProperty("devflow.modules.capacity.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.time.enabled", Boolean.class, false)
                && environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.capacity.snapshot.enabled", Boolean.class, false)) {
            capabilities.add("capacity-snapshot");
            capabilities.add("delivery-capacity-snapshots");
            if (environment.getProperty("devflow.capacity.snapshot.scheduler.enabled", Boolean.class, false))
                capabilities.add("capacity-snapshot-scheduler");
        }
        if (environment.getProperty("devflow.modules.time.enabled", Boolean.class, false)) {
            capabilities.add("time-entry-api");
            capabilities.add("project-time-activity-filter");
            capabilities.add("project-time-activity-directory");
            capabilities.add("time-change-retry");
            capabilities.add("project-time-period-lock");
            capabilities.add("time-entry-approval");
            capabilities.add("time-approval-queue");
        }
        if (environment.getProperty("devflow.modules.test-management.enabled", Boolean.class, false)) {
            capabilities.add("test-management-api");
            capabilities.add("test-case-export");
            capabilities.add("test-case-filter");
            capabilities.add("test-case-requirement-filter");
            capabilities.add("test-case-requirement-version-filter");
            capabilities.add("test-plan-execution-summary");
            if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)) capabilities.add("release-test-plans");
            if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false) && environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)) capabilities.add("release-requirement-test-evidence");
            capabilities.add("test-plan-case-search");
            capabilities.add("test-plan-search");
            capabilities.add("test-plan-cancel");
            capabilities.add("test-plan-assignment-cancel");
            capabilities.add("test-review-batch");
            capabilities.add("test-execution-summary");
            capabilities.add("test-execution-project-page");
            capabilities.add("test-execution-export");
            capabilities.add("test-execution-date-filter");
            capabilities.add("test-execution-plan-filter");
            if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false))
                capabilities.add("test-execution-defect-links");
            if (environment.getProperty("devflow.modules.attachments.enabled", Boolean.class, false))
                capabilities.add("test-execution-evidence");
            if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)) {
                capabilities.add("delivery-quality-overview");
                capabilities.add("personal-test-assignments");
                capabilities.add("personal-test-assignments-batches");
                capabilities.add("personal-test-executions");
                capabilities.add("personal-test-executions-project-page");
                capabilities.add("personal-test-executions-result-filter");
                capabilities.add("personal-test-executions-keyword-filter");
                capabilities.add("personal-test-reviews");
                capabilities.add("personal-test-review-results");
                capabilities.add("personal-test-review-disposition");
            }
        }
        if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.modules.time.enabled", Boolean.class, false)) {
            capabilities.add("delivery-time-overview");
            capabilities.add("personal-time-portfolio");
            capabilities.add("personal-time-batches");
            capabilities.add("personal-time-status-filter");
            capabilities.add("personal-time-project-filter");
            capabilities.add("personal-time-work-item-filter");
            capabilities.add("personal-time-project-choices");
            capabilities.add("personal-time-project-choice-batches");
            capabilities.add("personal-time-approval-projects");
            capabilities.add("personal-time-approval-overview");
            capabilities.add("personal-time-activity-filter");
        }
        if (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false))
        {
            capabilities.add("requirement-work-item-link");
            capabilities.add("requirement-work-item-summary");
            capabilities.add("requirement-work-item-status-filter");
        }
        if (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                && initialCreation.getIfAvailable() != null) {
            capabilities.add("manual-task-source-bound");
            capabilities.add("manual-task-initial-planning");
            capabilities.add("manual-task-initial-priority");
            if (environment.getProperty("devflow.project.api.enabled", Boolean.class, false))
                capabilities.add("manual-task-inherit-target-version");
        }
        if (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.project.api.enabled", Boolean.class, false)) {
            capabilities.add("delivery-requirement-overview");
            capabilities.add("requirement-target-version");
            capabilities.add("requirement-milestone");
            capabilities.add("requirement-version-references");
            capabilities.add("requirement-iteration");
            capabilities.add("requirement-iteration-summary");
        }
        if (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.project.api.enabled", Boolean.class, false))
            capabilities.add("personal-requirement-acceptance");
        if (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                && environment.getProperty("devflow.project.api.enabled", Boolean.class, false)) {
            capabilities.add("delivery-work-overview");
            capabilities.add("work-item-target-version");
            capabilities.add("work-item-milestone");
            capabilities.add("work-item-version-references");
            capabilities.add("work-item-iteration");
        }
        return new AssemblyStatus("1.0.0-SNAPSHOT", plan.startupOrder(), capabilities);
    }

    @Bean
    TenantBoundaryGuard tenantBoundaryGuard() {
        return new TenantBoundaryGuard();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(
            prefix = "devflow.modules.project",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true)
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    static class ProjectConfiguration {
        @Bean
        @ConditionalOnProperty(
                prefix = "devflow.authorization",
                name = "mode",
                havingValue = "memory",
                matchIfMissing = true)
        InMemoryProjectAccessService projectAccessService(TenantBoundaryGuard tenantBoundaryGuard) {
            return new InMemoryProjectAccessService(tenantBoundaryGuard);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        JdbcProjectGuestEligibility guestEligibility(
                DataSource dataSource,
                JdbcTenantRegistryRepository tenantRegistry,
                JdbcTenantMembershipRepository memberships) {
            ProjectSchemaMigrator.migrate(dataSource);
            return new JdbcProjectGuestEligibility(dataSource, tenantRegistry, memberships);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        JdbcProjectAccessService databaseProjectAccess(
                DataSource dataSource,
                AssemblyPlan plan,
                JdbcTenantRegistryRepository tenantRegistry,
                JdbcTenantMembershipRepository memberships,
                TenantBoundaryGuard guard,
                JdbcProjectGuestEligibility guests) {
            ProjectSchemaMigrator.migrate(dataSource);
            return new JdbcProjectAccessService(dataSource, guard, tenantRegistry, memberships, guests);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        JdbcProjectDirectory projectDirectory(
                DataSource dataSource,
                JdbcProjectAccessService access,
                JdbcTenantRegistryRepository registry,
                JdbcTenantMembershipRepository memberships,
                JdbcTenantAdministrator admins,
                TenantBoundaryGuard guard) {
            return new JdbcProjectDirectory(dataSource, access, registry, memberships, admins, guard, access);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        com.yunect.devflow.project.api.ProjectHierarchyPort projectHierarchy(
                DataSource dataSource, JdbcProjectAccessService access) {
            ProjectSchemaMigrator.migrate(dataSource);
            return new com.yunect.devflow.project.internal.JdbcProjectHierarchy(dataSource, access);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        com.yunect.devflow.project.internal.JdbcProjectReleaseVersion projectReleaseVersions(
                DataSource dataSource, JdbcProjectAccessService access) {
            return new com.yunect.devflow.project.internal.JdbcProjectReleaseVersion(dataSource, access);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        com.yunect.devflow.project.internal.JdbcProjectMilestone projectMilestones(
                DataSource dataSource, JdbcProjectAccessService access) {
            return new com.yunect.devflow.project.internal.JdbcProjectMilestone(dataSource, access);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.project.api", name = "enabled", havingValue = "true")
        com.yunect.devflow.project.api.MilestoneVersionPort milestoneVersion(
                DataSource dataSource,
                JdbcProjectAccessService access,
                com.yunect.devflow.project.internal.JdbcProjectMilestone milestones,
                com.yunect.devflow.project.internal.JdbcProjectReleaseVersion versions) {
            return new com.yunect.devflow.project.internal.JdbcMilestoneVersion(
                    dataSource, access, milestones, versions);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        com.yunect.devflow.project.api.ProjectIterationService projectIterations(
                DataSource dataSource, JdbcProjectAccessService access) {
            return new com.yunect.devflow.project.internal.JdbcProjectIteration(dataSource, access);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        JdbcProjectInvitationService projectInvitations(
                DataSource dataSource,
                JdbcProjectAccessService access,
                JdbcTenantRegistryRepository registry,
                JdbcTenantMembershipRepository memberships,
                TenantBoundaryGuard guard) {
            return new JdbcProjectInvitationService(dataSource, access, registry, memberships, guard);
        }
    }

    @ConditionalOnProperty(
            prefix = "devflow.modules.work-item",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true)
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    @Configuration(proxyBeanMethods = false)
    static class WorkItemConfiguration {
        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        com.yunect.devflow.workitem.api.WorkItemWorkflowPort workItemWorkflow(
                DataSource dataSource, ProjectAccessPort access) {
            WorkItemSchemaMigrator.migrate(dataSource);
            return new com.yunect.devflow.workitem.internal.WorkItemWorkflowConfiguration(dataSource, access);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        com.yunect.devflow.workitem.api.WorkItemCustomFieldsPort workItemCustomFields(DataSource dataSource, ProjectAccessPort access) {
            WorkItemSchemaMigrator.migrate(dataSource);
            return new com.yunect.devflow.workitem.internal.WorkItemCustomFields(dataSource, access);
        }

        @Bean
        @ConditionalOnProperty(
                prefix = "devflow.authorization",
                name = "mode",
                havingValue = "memory",
                matchIfMissing = true)
        InMemoryWorkItemCommandService workItemCommandService(ProjectAccessPort projectAccessService) {
            return new InMemoryWorkItemCommandService(projectAccessService);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        com.yunect.devflow.workitem.api.WorkItemAcknowledgementPort workItemAcknowledgements(
                DataSource dataSource, ProjectAccessPort access) {
            WorkItemSchemaMigrator.migrate(dataSource);
            return new com.yunect.devflow.workitem.internal.WorkItemAcknowledgementService(dataSource, access);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        com.yunect.devflow.workitem.api.WorkItemReturnPort workItemReturns(
                DataSource dataSource, ProjectAccessPort access, ProjectSubjectEligibilityPort eligibility) {
            WorkItemSchemaMigrator.migrate(dataSource);
            return new com.yunect.devflow.workitem.internal.WorkItemReturnService(dataSource, access, eligibility);
        }

        @Bean
        @ConditionalOnProperty(prefix = "devflow.authorization", name = "mode", havingValue = "database")
        JdbcWorkItemService persistentWorkItemService(
                DataSource dataSource,
                ProjectAccessPort projectAccessService,
                ProjectSubjectEligibilityPort eligibility,
                ObjectProvider<RequirementReadPort> requirementPorts) {
            WorkItemSchemaMigrator.migrate(dataSource);
            return new JdbcWorkItemService(
                    dataSource, projectAccessService, eligibility, (actor, project, id, version) -> {
                        var port = requirementPorts.getIfAvailable();
                        if (port == null) throw new IllegalArgumentException("requirement module unavailable");
                        port.getVersion(actor, project, id, version);
                    });
        }
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.capacity", name = "enabled", havingValue = "true")
    com.yunect.devflow.capacity.api.PersonalCapacityRecordPort personalCapacityRecords(DataSource dataSource, Environment environment) {
        if ("tenant-module".equals(environment.getProperty("devflow.data-isolation.mode", "shared"))) {
            com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.requireSplitCompatible(dataSource);
            ControlSchemaReadiness.verify(dataSource, "classpath:db/migration/capacity_global", "flyway_capacity_global_history");
        } else com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(dataSource);
        return new com.yunect.devflow.capacity.internal.PersonalCapacityRecordService(dataSource);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.capacity", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.capacity.api.ProjectCapacityPlanPort projectCapacityPlans(
            DataSource dataSource,
            ProjectAccessPort access,
            ObjectProvider<ProjectSubjectEligibilityPort> eligibility) {
        com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(dataSource);
        return new com.yunect.devflow.capacity.internal.ProjectCapacityPlanService(
                dataSource, access, eligibility.getIfAvailable(() -> (subject, project) -> false));
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.capacity.internal.JdbcCapacitySnapshotPolicy capacitySnapshotPolicy(
            DataSource dataSource, ProjectAccessPort access) {
        com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(dataSource);
        return new com.yunect.devflow.capacity.internal.JdbcCapacitySnapshotPolicy(dataSource, access);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.capacity.api.ProjectCapacitySnapshotAttemptsPort capacitySnapshotAttempts(
            DataSource dataSource, ProjectAccessPort access) {
        com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(dataSource);
        return new com.yunect.devflow.capacity.internal.JdbcCapacitySnapshotAttempts(dataSource, access);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.capacity.api.ProjectCapacitySnapshotPort projectCapacitySnapshots(
            DataSource dataSource,
            ProjectAccessPort access,
            com.yunect.devflow.capacity.api.ProjectCapacityPlanPort plans,
            com.yunect.devflow.time.api.TimeEntryService time,
            Environment env) {
        com.yunect.devflow.capacity.internal.CapacitySchemaMigrator.migrate(dataSource);
        var window = new com.yunect.devflow.capacity.api.DailyCaptureWindow(
                java.time.ZoneId.of(env.getRequiredProperty("devflow.capacity.snapshot.zone")),
                java.time.LocalTime.parse(env.getRequiredProperty("devflow.capacity.snapshot.start")),
                java.time.Duration.parse(env.getRequiredProperty("devflow.capacity.snapshot.duration")));
        return new com.yunect.devflow.capacity.internal.JdbcProjectCapacitySnapshot(
                dataSource, access, plans, time, java.time.Clock.systemUTC(), window);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.personal-workbench", name = "enabled", havingValue = "true")
    com.yunect.devflow.personal.internal.WorkbenchPreferencesService workbenchPreferences(DataSource dataSource, Environment environment) {
        preparePersonalSchema(dataSource, environment);
        return new com.yunect.devflow.personal.internal.WorkbenchPreferencesService(dataSource);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.personal-workbench", name = "enabled", havingValue = "true")
    com.yunect.devflow.personal.internal.RecentProjectsService recentProjects(DataSource dataSource, Environment environment) {
        preparePersonalSchema(dataSource, environment);
        return new com.yunect.devflow.personal.internal.RecentProjectsService(dataSource);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.personal-workbench", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.personal.internal.DeferredWorkService deferredWork(DataSource dataSource) {
        com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrate(dataSource);
        return new com.yunect.devflow.personal.internal.DeferredWorkService(dataSource);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.personal-workbench", name = "enabled", havingValue = "true")
    com.yunect.devflow.personal.internal.PersonalWorkOrderService personalWorkOrder(DataSource dataSource, Environment environment) {
        preparePersonalSchema(dataSource, environment);
        return new com.yunect.devflow.personal.internal.PersonalWorkOrderService(dataSource);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.personal-workbench", name = "enabled", havingValue = "true")
    com.yunect.devflow.personal.internal.PersonalSavedViewsService personalSavedViews(DataSource dataSource, Environment environment) {
        preparePersonalSchema(dataSource, environment);
        return new com.yunect.devflow.personal.internal.PersonalSavedViewsService(dataSource);
    }

    private static void preparePersonalSchema(DataSource source, Environment environment) {
        if ("tenant-module".equals(environment.getProperty("devflow.data-isolation.mode", "shared")))
            ControlSchemaReadiness.verify(source, "classpath:db/migration/personal_global", "flyway_personal_global_history");
        else com.yunect.devflow.personal.internal.PersonalSchemaMigrator.migrate(source);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.baseline.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.baseline.internal.JdbcProjectBaseline projectBaseline(
            DataSource dataSource, ProjectAccessPort access) {
        com.yunect.devflow.baseline.internal.BaselineSchemaMigrator.migrate(dataSource);
        return new com.yunect.devflow.baseline.internal.JdbcProjectBaseline(dataSource, access);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.release.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.release.api.ReleaseReviewPort releaseReviews(
            DataSource ds,
            ProjectAccessPort access,
            com.yunect.devflow.project.api.ProjectReleaseVersionReadPort versions) {
        com.yunect.devflow.release.internal.ReleaseSchemaMigrator.migrate(ds);
        return new com.yunect.devflow.release.internal.JdbcReleaseReviews(ds, access, versions);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.release.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.release.api.ReleaseAssignmentPort releaseAssignments(
            DataSource ds,
            ProjectAccessPort access,
            com.yunect.devflow.project.api.ProjectReleaseVersionReadPort versions,
            ObjectProvider<ProjectSubjectEligibilityPort> eligibility) {
        com.yunect.devflow.release.internal.ReleaseSchemaMigrator.migrate(ds);
        return new com.yunect.devflow.release.internal.JdbcReleaseAssignments(
                ds, access, versions, eligibility.getIfAvailable(() -> (subject, project) -> false));
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnExpression(
            "'${devflow.modules.weekly.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    static class WeeklyConfiguration {
        @Bean
        com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy weeklyPolicy(
                DataSource ds, ProjectAccessPort access, ObjectProvider<ProjectSubjectEligibilityPort> eligibility) {
            com.yunect.devflow.weekly.internal.WeeklySchemaMigrator.migrate(ds);
            return new com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy(
                    ds, access, eligibility.getIfAvailable(() -> (subject, project) -> false));
        }

        private com.yunect.devflow.weekly.api.WeeklySnapshotWindow window(Environment env, String prefix) {
            return new com.yunect.devflow.weekly.api.WeeklySnapshotWindow(
                    java.time.ZoneId.of(env.getRequiredProperty("devflow.weekly.zone")),
                    java.time.LocalTime.parse(env.getRequiredProperty(prefix + ".start")),
                    java.time.Duration.parse(env.getRequiredProperty(prefix + ".duration")));
        }

        @Bean
        com.yunect.devflow.weekly.internal.JdbcWeeklyActions weeklyActions(
                DataSource ds,
                ProjectAccessPort access,
                com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy policy,
                com.yunect.devflow.weekly.internal.JdbcWeeklyReport reports,
                WorkItemQueryService items,
                com.yunect.devflow.workitem.api.IdempotentWorkItemCommandService commands,
                ObjectProvider<com.yunect.devflow.workitem.api.InitialWorkItemCreationService> initial) {
            var service = initial.getIfAvailable();
            return new com.yunect.devflow.weekly.internal.JdbcWeeklyActions(
                    ds,
                    access,
                    policy,
                    reports,
                    items,
                    commands,
                    service instanceof com.yunect.devflow.workitem.api.StandaloneInitialWorkItemCreationService planned
                            ? planned
                            : null);
        }

        @Bean
        com.yunect.devflow.weekly.internal.JdbcWeeklyAttempts weeklyAttempts(
                DataSource ds, ProjectAccessPort access, com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy policy) {
            return new com.yunect.devflow.weekly.internal.JdbcWeeklyAttempts(ds, access);
        }

        @Bean
        com.yunect.devflow.weekly.internal.JdbcWeeklySnapshot weeklySnapshots(
                DataSource ds,
                ProjectAccessPort access,
                WorkItemQueryService items,
                Environment env,
                com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy policy,
                ObjectProvider<com.yunect.devflow.test.api.TestExecutionMetricsPort> metrics) {
            return new com.yunect.devflow.weekly.internal.JdbcWeeklySnapshot(
                    ds,
                    access,
                    items,
                    java.time.Clock.systemUTC(),
                    window(env, "devflow.weekly.capture"),
                    policy,
                    env.getProperty("devflow.weekly.metrics.test-executions.enabled", Boolean.class, false),
                    metrics.getIfAvailable());
        }

        @Bean
        com.yunect.devflow.weekly.internal.JdbcWeeklyReport weeklyReports(
                DataSource ds,
                ProjectAccessPort access,
                Environment env,
                com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy policy,
                com.yunect.devflow.weekly.internal.JdbcWeeklySnapshot snapshots) {
            return new com.yunect.devflow.weekly.internal.JdbcWeeklyReport(
                    ds,
                    access,
                    snapshots,
                    java.time.Clock.systemUTC(),
                    window(env, "devflow.weekly.generation"),
                    policy);
        }

        @Bean
        @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
        WeeklyProjectOperations sharedWeeklyServices(
                com.yunect.devflow.weekly.internal.JdbcWeeklyPolicy policy,
                com.yunect.devflow.weekly.internal.JdbcWeeklySnapshot snapshots,
                com.yunect.devflow.weekly.internal.JdbcWeeklyReport reports,
                com.yunect.devflow.weekly.internal.JdbcWeeklyAttempts attempts,
                com.yunect.devflow.weekly.internal.JdbcWeeklyActions actions) {
            return new SharedWeeklyServices(policy, snapshots, reports, attempts, actions);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "devflow.modules.time", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    static class TimeConfiguration {
        @Bean
        com.yunect.devflow.time.api.TimeApprovalPort timeApproval(DataSource dataSource, ProjectAccessPort access) {
            TimeSchemaMigrator.migrate(dataSource);
            return new com.yunect.devflow.time.internal.JdbcTimeApproval(dataSource, access);
        }

        @Bean
        com.yunect.devflow.time.api.TimePeriodLockPort timePeriodLock(DataSource dataSource, ProjectAccessPort access) {
            TimeSchemaMigrator.migrate(dataSource);
            return new com.yunect.devflow.time.internal.JdbcTimePeriodLock(dataSource, access);
        }

        @Bean
        JdbcTimeEntryService timeEntryService(
                DataSource dataSource, ProjectAccessPort access, WorkItemQueryService workItems) {
            TimeSchemaMigrator.migrate(dataSource);
            return new JdbcTimeEntryService(dataSource, access, workItems);
        }

        @Bean
        com.yunect.devflow.time.internal.JdbcTimeActivityDirectory timeActivityDirectory(
                DataSource dataSource, ProjectAccessPort access) {
            TimeSchemaMigrator.migrate(dataSource);
            return new com.yunect.devflow.time.internal.JdbcTimeActivityDirectory(dataSource, access);
        }
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.test-management.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    TestManagementService testManagementService(
            DataSource dataSource,
            ProjectAccessPort access,
            com.yunect.devflow.project.api.ProjectSubjectEligibilityPort eligibility,
            ObjectProvider<RequirementReadPort> requirements) {
        TestManagementSchemaMigrator.migrate(dataSource);
        return new TestManagementService(
                dataSource,
                access,
                (actor, project, id, version) -> {
                    var port = requirements.getIfAvailable();
                    if (port == null) throw new IllegalArgumentException("requirement module unavailable");
                    port.getVersion(actor, project, id, version);
                },
                eligibility);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.test-management.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.test.api.TestExecutionDefectPort testExecutionDefectLinks(
            DataSource dataSource, ProjectAccessPort access, WorkItemQueryService workItems) {
        return new com.yunect.devflow.test.internal.TestExecutionDefectLinks(
                dataSource, access, (actor, project, id) -> {
                    var item = workItems.get(actor, project, new com.yunect.devflow.workitem.api.WorkItemId(id));
                    if (item.type() != com.yunect.devflow.workitem.api.WorkItemType.DEFECT)
                        throw new IllegalArgumentException("work item is not a defect");
                });
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementTargetVersionService requirementTargetVersions(
            DataSource dataSource,
            ProjectAccessPort access,
            RequirementReadPort requirements,
            com.yunect.devflow.project.api.ProjectReleaseVersionReadPort versions) {
        return new com.yunect.devflow.requirement.internal.RequirementTargetVersionService(
                dataSource, access, requirements, versions);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementMilestoneService requirementMilestones(
            DataSource dataSource,
            ProjectAccessPort access,
            RequirementReadPort requirements,
            com.yunect.devflow.project.api.ProjectMilestoneReadPort milestones) {
        return new com.yunect.devflow.requirement.internal.RequirementMilestoneService(
                dataSource, access, requirements, milestones);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementIterationService requirementIterations(
            DataSource dataSource,
            ProjectAccessPort access,
            RequirementReadPort requirements,
            com.yunect.devflow.project.api.ProjectIterationService iterations) {
        return new com.yunect.devflow.requirement.internal.RequirementIterationService(
                dataSource, access, requirements, iterations);
    }

    @Bean
    @ConditionalOnExpression(
            "('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true') && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementHierarchyService requirementHierarchy(
            DataSource dataSource, ProjectAccessPort access, RequirementReadPort requirements) {
        return new com.yunect.devflow.requirement.internal.RequirementHierarchyService(
                dataSource, access, requirements);
    }

    @Bean
    @ConditionalOnExpression(
            "('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true') && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementExcelImportService requirementExcelImport(
            DataSource dataSource, ProjectAccessPort access) {
        return new com.yunect.devflow.requirement.internal.RequirementExcelImportService(dataSource, access);
    }

    @Bean
    @ConditionalOnExpression(
            "('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true') && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementLifecycleService requirementLifecycle(
            DataSource dataSource, ProjectAccessPort access, RequirementReadPort requirements) {
        return new com.yunect.devflow.requirement.internal.RequirementLifecycleService(
                dataSource, access, requirements);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.modules.baseline.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementChangeService requirementChanges(
            DataSource dataSource, ProjectAccessPort access, RequirementReadPort requirements) {
        return new com.yunect.devflow.requirement.internal.RequirementChangeService(dataSource, access, requirements);
    }

    @Bean
    @ConditionalOnExpression(
            "('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true') && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementCriteriaService requirementCriteria(
            DataSource dataSource, ProjectAccessPort access, RequirementReadPort requirements) {
        return new com.yunect.devflow.requirement.internal.RequirementCriteriaService(dataSource, access, requirements);
    }

    @Bean
    @ConditionalOnExpression(
            "('${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true') && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.requirement.internal.RequirementAcceptanceOwnerService requirementAcceptanceOwners(
            DataSource dataSource,
            ProjectAccessPort access,
            RequirementReadPort requirements,
            ObjectProvider<ProjectSubjectEligibilityPort> eligibility) {
        return new com.yunect.devflow.requirement.internal.RequirementAcceptanceOwnerService(
                dataSource, access, requirements, eligibility.getIfAvailable(() -> (subject, project) -> false));
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.workitem.internal.WorkItemTargetVersionService workItemTargetVersions(
            DataSource dataSource,
            ProjectAccessPort access,
            com.yunect.devflow.workitem.api.WorkItemQueryService items,
            com.yunect.devflow.project.api.ProjectReleaseVersionReadPort versions) {
        return new com.yunect.devflow.workitem.internal.WorkItemTargetVersionService(
                dataSource, access, items, versions);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.workitem.internal.WorkItemMilestoneService workItemMilestones(
            DataSource dataSource,
            ProjectAccessPort access,
            com.yunect.devflow.workitem.api.WorkItemQueryService items,
            com.yunect.devflow.project.api.ProjectMilestoneReadPort milestones) {
        return new com.yunect.devflow.workitem.internal.WorkItemMilestoneService(dataSource, access, items, milestones);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.workitem.internal.WorkItemIterationService workItemIterations(
            DataSource dataSource,
            ProjectAccessPort access,
            com.yunect.devflow.workitem.api.WorkItemQueryService items,
            com.yunect.devflow.project.api.ProjectIterationService iterations) {
        return new com.yunect.devflow.workitem.internal.WorkItemIterationService(dataSource, access, items, iterations);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.work-item.api", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.workitem.internal.WorkItemHierarchyService workItemHierarchy(
            DataSource dataSource,
            ProjectAccessPort access,
            com.yunect.devflow.workitem.api.WorkItemQueryService items,
            ObjectProvider<ProjectSubjectEligibilityPort> eligibility) {
        return new com.yunect.devflow.workitem.internal.WorkItemHierarchyService(
                dataSource, access, items, eligibility.getIfAvailable(() -> (subject, project) -> false));
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.work-item.api", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.workitem.internal.WorkItemDependencyService workItemDependencies(
            DataSource dataSource,
            ProjectAccessPort access,
            com.yunect.devflow.workitem.api.WorkItemQueryService items) {
        return new com.yunect.devflow.workitem.internal.WorkItemDependencyService(dataSource, access, items);
    }

    @Bean
    JdbcTenantRegistryRepository tenantRegistry(DataSource dataSource, Environment environment) {
        if ("tenant-module".equals(environment.getProperty("devflow.data-isolation.mode", "shared")))
            ControlSchemaReadiness.verify(dataSource, "classpath:db/migration/tenant", "flyway_schema_history");
        else TenantSchemaMigrator.migrate(dataSource);
        return new JdbcTenantRegistryRepository(dataSource);
    }

    @Bean
    JdbcTenantMembershipRepository tenantMembershipRepository(
            DataSource dataSource, JdbcTenantRegistryRepository tenantRegistry) {
        return new JdbcTenantMembershipRepository(dataSource);
    }

    @Bean
    JdbcTenantAdministrator tenantAdministrator(
            DataSource dataSource,
            JdbcTenantRegistryRepository registry,
            JdbcTenantMembershipRepository memberships,
            TenantBoundaryGuard guard) {
        return new JdbcTenantAdministrator(dataSource, registry, memberships, guard);
    }

    @Bean
    com.yunect.devflow.tenant.api.TenantMemberAdministrationPort tenantMemberAdministration(
            DataSource source, JdbcTenantAdministrator administrators) {
        return new com.yunect.devflow.tenant.internal.JdbcTenantMemberAdministration(source, administrators);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.api.enabled:false}' == 'true' || '${devflow.work-item.api.enabled:false}' == 'true' || '${devflow.project.api.enabled:false}' == 'true' || '${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.modules.time.enabled:false}' == 'true' || '${devflow.modules.test-management.enabled:false}' == 'true' || '${devflow.modules.design-artifact.enabled:false}' == 'true' || '${devflow.modules.attachments.enabled:false}' == 'true' || '${devflow.modules.personal-workbench.enabled:false}' == 'true' || '${devflow.modules.weekly.enabled:false}' == 'true' || '${devflow.modules.release.enabled:false}' == 'true'")
    OidcContextFactory oidcContextFactory(
            Environment environment,
            JdbcTenantRegistryRepository tenants,
            JdbcTenantMembershipRepository memberships,
            AssemblyPlan plan) {
        boolean localAuth = environment.getProperty("devflow.local-auth.enabled", Boolean.class, false)
                && "off".equals(environment.getProperty("yun.oidc.mode", "off"));
        if ((!"resource-server".equals(environment.getProperty("yun.oidc.mode")) && !localAuth)
                || !"database".equals(environment.getProperty("devflow.authorization.mode"))
                || (environment.getProperty("devflow.modules.personal-workbench.enabled", Boolean.class, false)
                        && !plan.startupOrder().containsAll(List.of("security", "tenant", "personal-workbench")))
                || (environment.getProperty("devflow.api.enabled", Boolean.class, false)
                        && !plan.startupOrder().containsAll(List.of("project", "requirement")))
                || (environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                        && !plan.startupOrder().containsAll(List.of("project", "work-item")))
                || (environment.getProperty("devflow.requirement.api.enabled", Boolean.class, false)
                        && !plan.startupOrder().containsAll(List.of("project", "requirement")))
                || (environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                        && !plan.startupOrder().contains("project"))
                || (environment.getProperty("devflow.modules.release.enabled", Boolean.class, false)
                        && (!environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                                || !plan.startupOrder().containsAll(List.of("project", "release"))))
                || (environment.getProperty("devflow.modules.weekly.enabled", Boolean.class, false)
                        && (!environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                                || !environment.getProperty("devflow.work-item.api.enabled", Boolean.class, false)
                                || !plan.startupOrder().containsAll(List.of("project", "work-item", "weekly"))))
                || (environment.getProperty("devflow.modules.code-reference.enabled", Boolean.class, false)
                        && (!environment.getProperty("devflow.project.api.enabled", Boolean.class, false)
                                || !plan.startupOrder().containsAll(List.of("project", "code-reference"))))
                || (environment.getProperty("devflow.modules.test-management.enabled", Boolean.class, false)
                        && !plan.startupOrder().containsAll(List.of("project", "test-management")))
                || (environment.getProperty("devflow.modules.design-artifact.enabled", Boolean.class, false)
                        && !plan.startupOrder().containsAll(List.of("project", "requirement", "design-artifact")))
                || (environment.getProperty("devflow.modules.attachments.enabled", Boolean.class, false)
                        && !plan.startupOrder().containsAll(List.of("project", "attachments")))) {
            throw new IllegalStateException(
                    "API requires local or OIDC authentication, database authorization and required modules");
        }
        return new OidcContextFactory(tenants, memberships);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.api.enabled:false}' == 'true' || '${devflow.work-item.api.enabled:false}' == 'true' || '${devflow.project.api.enabled:false}' == 'true' || '${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.modules.time.enabled:false}' == 'true' || '${devflow.modules.test-management.enabled:false}' == 'true' || '${devflow.modules.design-artifact.enabled:false}' == 'true' || '${devflow.modules.attachments.enabled:false}' == 'true'")
    ProjectContextFactory projectContextFactory(
            OidcContextFactory identities, com.yunect.devflow.project.api.ProjectGuestAccessPort guests) {
        return new ProjectContextFactory(identities, guests);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.code.internal.CodeReferenceService codeReferences(
            DataSource dataSource, ProjectAccessPort access, WorkItemQueryService workItems) {
        com.yunect.devflow.code.internal.CodeReferenceSchemaMigrator.migrate(dataSource);
        return new com.yunect.devflow.code.internal.CodeReferenceService(
                dataSource,
                access,
                (actor, project, id) ->
                        workItems.get(actor, project, new com.yunect.devflow.workitem.api.WorkItemId(id)));
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.code.api.ProjectRepositoryPort projectRepositories(
            DataSource dataSource, ProjectAccessPort access) {
        com.yunect.devflow.code.internal.CodeReferenceSchemaMigrator.migrate(dataSource);
        return new com.yunect.devflow.code.internal.ProjectRepositoryCatalog(dataSource, access);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    com.yunect.devflow.code.api.BusinessCodeLinksPort businessCodeLinks(DataSource source) {
        return new com.yunect.devflow.code.internal.BusinessCodeLinkQuery(source);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.requirement.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    JdbcRequirementStore requirementStore(
            DataSource dataSource, AssemblyPlan plan, JdbcTenantRegistryRepository tenantRegistry) {
        RequirementSchemaMigrator.migrate(dataSource);
        return new JdbcRequirementStore(dataSource);
    }

    @Bean
    @ConditionalOnExpression(
            "'${devflow.modules.requirement.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
    RequirementService requirementService(ProjectAccessPort projectAccess, JdbcRequirementStore store) {
        return new RequirementService(projectAccess, store);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.ai-runtime", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    JdbcAiRunStore aiRunStore(DataSource dataSource, AssemblyPlan plan, JdbcTenantRegistryRepository tenantRegistry, Environment environment) {
        if ("tenant-module".equals(environment.getProperty("devflow.data-isolation.mode", "shared")))
            throw new IllegalStateException("AI runtime does not yet support tenant-isolated storage");
        AiSchemaMigrator.migrate(dataSource);
        return new JdbcAiRunStore(dataSource);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.ai-runtime", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    AiRunService aiRunService(ProjectAccessPort projectAccess, JdbcAiRunStore store, SourceAccessPort sourceAccess) {
        return new AiRunService(projectAccess, store, sourceAccess);
    }

    @Bean
    @ConditionalOnProperty(prefix = "devflow.modules.ai-runtime", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'shared'")
    @ConditionalOnMissingBean(SourceAccessPort.class)
    SourceContentPort requirementSourceAccess(RequirementReadPort requirements) {
        return (context, project, source) -> {
            if (!"requirement".equals(source.type())) throw new SecurityException("unsupported source type");
            final UUID id;
            final long version;
            try {
                id = UUID.fromString(source.id());
                version = Long.parseLong(source.version());
            } catch (IllegalArgumentException ex) {
                throw new SecurityException("invalid requirement source", ex);
            }
            var value = requirements.getVersion(context, project, id, version);
            return new SourceContent(source, value.title(), value.description());
        };
    }

    private static List<ModuleSelection> moduleSelections(Environment environment) {
        var moduleManagement = selection(
                module("module-management"), ModuleRole.FOUNDATION, enabled(environment, "module-management"));
        var security = selection(
                module("security", requires("module-management")),
                ModuleRole.FOUNDATION,
                enabled(environment, "security"));
        var tenant = selection(
                module("tenant", requires("security")), ModuleRole.FOUNDATION, enabled(environment, "tenant"));
        var project = selection(
                module("project", requires("security"), requires("tenant")),
                ModuleRole.BUSINESS,
                enabled(environment, "project"));
        var workItem = selection(
                module("work-item", requires("project")), ModuleRole.BUSINESS, enabled(environment, "work-item"));
        var codeReference = selection(
                module("code-reference", requires("project")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.code-reference.enabled", Boolean.class, false));
        var personalWorkbench = selection(
                module("personal-workbench", requires("security"), requires("tenant")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.personal-workbench.enabled", Boolean.class, false));
        var release = selection(
                module("release", requires("project")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.release.enabled", Boolean.class, false));
        var weekly = selection(
                module("weekly", requires("project"), requires("work-item")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.weekly.enabled", Boolean.class, false));
        var baseline = selection(
                module("baseline", requires("project")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.baseline.enabled", Boolean.class, false));
        var time = selection(
                module("time", requires("project"), requires("work-item")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.time.enabled", Boolean.class, false));
        var capacity = selection(
                module("capacity", requires("project"), requires("time")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.capacity.enabled", Boolean.class, false));
        var requirement = selection(
                module("requirement", requires("project")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.requirement.enabled", Boolean.class, false));
        var aiRuntime = selection(
                module("ai-runtime", requires("project"), requires("requirement")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.ai-runtime.enabled", Boolean.class, false)
                        && "shared".equals(environment.getProperty("devflow.data-isolation.mode", "shared")));
        var testManagement = selection(
                module("test-management", requires("project")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.test-management.enabled", Boolean.class, false));
        var designArtifact = selection(
                module("design-artifact", requires("project"), requires("requirement")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.design-artifact.enabled", Boolean.class, false));
        var attachments = selection(
                module("attachments", requires("project")),
                ModuleRole.BUSINESS,
                environment.getProperty("devflow.modules.attachments.enabled", Boolean.class, false));
        return List.of(
                moduleManagement,
                security,
                tenant,
                project,
                workItem,
                weekly,
                release,
                baseline,
                time,
                capacity,
                requirement,
                aiRuntime,
                testManagement,
                designArtifact,
                attachments,
                personalWorkbench,
                codeReference);
    }

    private static boolean enabled(Environment environment, String moduleId) {
        return environment.getProperty("devflow.modules.%s.enabled".formatted(moduleId), Boolean.class, true);
    }

    private static ModuleSelection selection(ModuleDescriptor descriptor, ModuleRole role, boolean enabled) {
        return new ModuleSelection(descriptor, role, enabled);
    }

    private static ModuleDescriptor module(String id, ModuleRequirement... requirements) {
        return new ModuleDescriptor(id, new ApiVersion(1, 0, 0), Set.of(requirements));
    }

    private static ModuleRequirement requires(String moduleId) {
        return new ModuleRequirement(moduleId, 1);
    }
}
