package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.Map;
import java.util.Optional;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class TenantModuleWorkItemAssemblyTest {
    @Test void rejectsEnabledApisWhenTheirBusinessModulesAreDisabled() {
        var configuration=new DevFlowCoreConfiguration();
        var planner=new com.yunect.devflow.module.api.ProductAssemblyPlanner(new com.yunect.devflow.module.api.ModuleAssemblyValidator());
        for (var module : List.of("project","work-item","requirement")) {
            var env=new org.springframework.mock.env.MockEnvironment()
                    .withProperty("devflow.modules."+module+".enabled","false")
                    .withProperty("devflow."+module+".api.enabled","true");
            var error=org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,()->configuration.assemblyPlan(planner,env));
            assertThat(error.getMessage()).contains("devflow."+module+".api.enabled", "devflow.modules."+module+".enabled");
        }
    }
    @Test void permitsDisabledBusinessModulesWhenTheirApisAreDisabled() {
        var configuration=new DevFlowCoreConfiguration();
        var planner=new com.yunect.devflow.module.api.ProductAssemblyPlanner(new com.yunect.devflow.module.api.ModuleAssemblyValidator());
        var env=new org.springframework.mock.env.MockEnvironment()
                .withProperty("devflow.modules.project.enabled","false")
                .withProperty("devflow.modules.work-item.enabled","false")
                .withProperty("devflow.modules.requirement.enabled","false");
        assertThat(configuration.assemblyPlan(planner,env).startupOrder())
                .doesNotContain("project","work-item","requirement");
    }
    @Test void isolatedAiIsRejectedBeforeAnyControlDatabaseMigration() {
        var control = org.mockito.Mockito.mock(javax.sql.DataSource.class);
        var env = new org.springframework.mock.env.MockEnvironment().withProperty("devflow.data-isolation.mode", "tenant-module");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> new DevFlowCoreConfiguration().aiRunStore(control, null, null, env));
        org.mockito.Mockito.verifyNoInteractions(control);
    }
    @Test void disabledWorkItemModuleDoesNotPublishWorkItemPorts() {
        new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module", "devflow.modules.work-item.enabled=false")
                .withBean(TenantModuleDataSources.class, () -> new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class, () -> id -> Optional.empty())
                .withBean(TenantMembershipPort.class, () -> (subject, tenant) -> false)
                .withBean(TenantAdministrationPort.class, () -> (actor, tenant) -> {})
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(ProjectReleaseVersionService.class)
                        .doesNotHaveBean(WorkItemQueryService.class).doesNotHaveBean(WorkItemHierarchyPort.class)
                        .doesNotHaveBean(WorkItemMilestonePort.class).doesNotHaveBean(WorkItemTargetVersionPort.class)
                        .doesNotHaveBean(WorkItemIterationPort.class).doesNotHaveBean(WorkItemDependencyPort.class));
    }
    @Test void assemblesTenantWeeklySchedulersWhenEnabled() {
        var sources=new TenantModuleDataSources(Map.of());
        var runner=new ApplicationContextRunner().withUserConfiguration(TenantWeeklyScheduledConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module","devflow.modules.weekly.enabled=true","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true",
                    "devflow.weekly.zone=UTC","devflow.weekly.capture.start=09:00","devflow.weekly.capture.duration=PT2H","devflow.weekly.generation.start=09:00","devflow.weekly.generation.duration=PT2H",
                    "devflow.weekly.capture.scheduler.issuer=issuer","devflow.weekly.capture.scheduler.subject=bot","devflow.weekly.generation.scheduler.issuer=issuer","devflow.weekly.generation.scheduler.subject=bot")
                .withBean(TenantModuleDataSources.class,()->sources).withBean(ProjectAccessPort.class,()->(a,p,action)->{})
                .withBean(ProjectSubjectEligibilityPort.class,()->(s,p)->true).withBean(WorkItemQueryService.class,()->org.mockito.Mockito.mock(WorkItemQueryService.class));
        runner.run(c->assertThat(c).hasNotFailed().doesNotHaveBean(TenantWeeklyScheduler.class));
        runner.withPropertyValues("devflow.weekly.capture.scheduler.enabled=true").run(c->assertThat(c).hasNotFailed().hasSingleBean(TenantWeeklyScheduler.class).hasSingleBean(TenantWeeklyScheduledConfiguration.Capture.class).doesNotHaveBean(TenantWeeklyScheduledConfiguration.Generation.class));
        runner.withPropertyValues("devflow.weekly.generation.scheduler.enabled=true").run(c->assertThat(c).hasNotFailed().hasSingleBean(TenantWeeklyScheduler.class).hasSingleBean(TenantWeeklyScheduledConfiguration.Generation.class).doesNotHaveBean(TenantWeeklyScheduledConfiguration.Capture.class));
    }
    @Test void assemblesWeeklyProjectOperationsOnlyWhenRequiredModulesAreEnabled() {
        var runner=new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module","devflow.project.api.enabled=true","devflow.work-item.api.enabled=true",
                        "devflow.weekly.zone=UTC","devflow.weekly.capture.start=09:00","devflow.weekly.capture.duration=PT2H",
                        "devflow.weekly.generation.start=09:00","devflow.weekly.generation.duration=PT2H")
                .withBean(TenantModuleDataSources.class,()->new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class,()->id->Optional.empty())
                .withBean(TenantMembershipPort.class,()->(subject,tenant)->false)
                .withBean(TenantAdministrationPort.class,()->(actor,tenant)->{});
        runner.run(context->assertThat(context).hasNotFailed().doesNotHaveBean(WeeklyProjectOperations.class));
        runner.withPropertyValues("devflow.modules.weekly.enabled=true").run(context->assertThat(context).hasNotFailed()
                .hasSingleBean(WeeklyProjectOperations.class).hasSingleBean(TenantScopedWeeklyServices.class));
    }
    @Test void gitLabTenantAssemblyNeverCreatesOrTouchesSharedBindingServices() {
        var shared=org.mockito.Mockito.mock(javax.sql.DataSource.class);
        new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class,GitLabWebhookConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module","devflow.modules.code-reference.enabled=true","devflow.project.api.enabled=true","devflow.gitlab.webhook.enabled=true")
                .withBean(javax.sql.DataSource.class,()->shared)
                .withBean(TenantModuleDataSources.class,()->new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class,()->id->Optional.empty())
                .withBean(TenantMembershipPort.class,()->(subject,tenant)->false)
                .withBean(TenantAdministrationPort.class,()->(actor,tenant)->{})
                .run(context->{assertThat(context).hasNotFailed().hasSingleBean(com.yunect.devflow.code.api.GitLabBindingPort.class)
                        .hasSingleBean(TenantScopedGitLabBindings.class).doesNotHaveBean(com.yunect.devflow.code.internal.GitLabBindingService.class)
                        .doesNotHaveBean(com.yunect.devflow.code.internal.GitLabPushIngestor.class);
                    org.mockito.Mockito.verifyNoInteractions(shared);});
    }
    @Test void assemblesProjectTargetsAndWorkItemRelationsFromTheirPublicPorts() {
        new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module")
                .withBean(TenantModuleDataSources.class, () -> new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class, () -> id -> Optional.empty())
                .withBean(TenantMembershipPort.class, () -> (subject, tenant) -> false)
                .withBean(TenantAdministrationPort.class, () -> (actor, tenant) -> {})
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ProjectIterationService.class)
                            .hasSingleBean(ProjectMilestoneService.class).hasSingleBean(ProjectReleaseVersionService.class)
                            .hasSingleBean(ProjectHierarchyPort.class).hasSingleBean(ProjectInvitationPort.class)
                            .hasSingleBean(MilestoneVersionPort.class)
                            .hasSingleBean(WorkItemIterationPort.class).hasSingleBean(WorkItemMilestonePort.class)
                            .hasSingleBean(WorkItemTargetVersionPort.class).hasSingleBean(WorkItemHierarchyPort.class)
                            .hasSingleBean(WorkItemDependencyPort.class);
                });
    }
    @Test void routesTestSearchAndDefectLinksOnlyWhenTheirModulesAreEnabled() {
        var runner = new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module")
                .withBean(TenantModuleDataSources.class, () -> new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class, () -> id -> Optional.empty())
                .withBean(TenantMembershipPort.class, () -> (subject, tenant) -> false)
                .withBean(TenantAdministrationPort.class, () -> (actor, tenant) -> {});
        runner.run(context -> assertThat(context).doesNotHaveBean(com.yunect.devflow.test.api.TestCaseSearchPort.class)
                .doesNotHaveBean(com.yunect.devflow.test.api.TestExecutionDefectPort.class));
        runner.withPropertyValues("devflow.modules.test-management.enabled=true")
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(com.yunect.devflow.test.api.TestCaseSearchPort.class)
                        .hasSingleBean(com.yunect.devflow.test.api.TestManagementPort.class)
                        .doesNotHaveBean(com.yunect.devflow.test.api.TestExecutionDefectPort.class));
        runner.withPropertyValues("devflow.modules.test-management.enabled=true", "devflow.work-item.api.enabled=true")
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(com.yunect.devflow.test.api.TestCaseSearchPort.class)
                        .hasSingleBean(com.yunect.devflow.test.api.TestExecutionDefectPort.class));
    }
    @Test void assemblesRequirementRoutesOnlyWhenEnabled() {
        var runner = new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module")
                .withBean(TenantModuleDataSources.class, () -> new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class, () -> id -> Optional.empty())
                .withBean(TenantMembershipPort.class, () -> (subject, tenant) -> false)
                .withBean(TenantAdministrationPort.class, () -> (actor, tenant) -> {});
        runner.run(context -> assertThat(context).doesNotHaveBean(com.yunect.devflow.requirement.api.RequirementManagementPort.class));
        runner.withPropertyValues("devflow.modules.requirement.enabled=true", "devflow.requirement.api.enabled=true")
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(com.yunect.devflow.requirement.api.RequirementManagementPort.class)
                        .hasSingleBean(com.yunect.devflow.requirement.api.RequirementCriteriaPort.class)
                        .hasSingleBean(com.yunect.devflow.requirement.api.RequirementLifecyclePort.class)
                        .hasSingleBean(com.yunect.devflow.requirement.api.RequirementHierarchyPort.class)
                        .hasSingleBean(com.yunect.devflow.requirement.api.RequirementAcceptanceOwnerPort.class)
                        .doesNotHaveBean(com.yunect.devflow.requirement.api.RequirementTargetVersionPort.class)
                        .doesNotHaveBean(com.yunect.devflow.requirement.api.RequirementMilestonePort.class)
                        .doesNotHaveBean(com.yunect.devflow.requirement.api.RequirementIterationPort.class));
        runner.withPropertyValues("devflow.modules.requirement.enabled=true", "devflow.requirement.api.enabled=true", "devflow.project.api.enabled=true")
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(com.yunect.devflow.requirement.api.RequirementTargetVersionPort.class)
                        .hasSingleBean(com.yunect.devflow.requirement.api.RequirementMilestonePort.class)
                        .hasSingleBean(com.yunect.devflow.requirement.api.RequirementIterationPort.class));
    }
    @Test void assemblesTenantRoutedTimeOnlyWhenEnabled() {
        var runner = new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module")
                .withBean(TenantModuleDataSources.class, () -> new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class, () -> id -> Optional.empty())
                .withBean(TenantMembershipPort.class, () -> (subject, tenant) -> false)
                .withBean(TenantAdministrationPort.class, () -> (actor, tenant) -> {});
        runner.run(context -> assertThat(context).hasNotFailed()
                .doesNotHaveBean(com.yunect.devflow.time.api.TimeEntryService.class)
                .doesNotHaveBean(com.yunect.devflow.time.api.TimeApprovalPort.class));
        runner.withPropertyValues("devflow.modules.time.enabled=true")
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(com.yunect.devflow.time.api.TimeEntryService.class)
                        .hasSingleBean(com.yunect.devflow.time.api.TimeApprovalPort.class)
                        .hasSingleBean(com.yunect.devflow.time.api.TimePeriodLockPort.class)
                        .hasSingleBean(com.yunect.devflow.time.api.TimeActivityDirectory.class));
    }
    @Test void assemblesBaselineAndChangeOnlyForEnabledModules() {
        var runner = new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module", "devflow.project.api.enabled=true")
                .withBean(TenantModuleDataSources.class, () -> new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class, () -> id -> Optional.empty())
                .withBean(TenantMembershipPort.class, () -> (subject, tenant) -> false)
                .withBean(TenantAdministrationPort.class, () -> (actor, tenant) -> {});
        runner.withPropertyValues("devflow.modules.baseline.enabled=true").run(context -> assertThat(context).hasNotFailed()
                .hasSingleBean(com.yunect.devflow.baseline.api.ProjectBaselinePort.class)
                .doesNotHaveBean(com.yunect.devflow.requirement.api.RequirementChangePort.class));
        runner.withPropertyValues("devflow.modules.baseline.enabled=true", "devflow.modules.requirement.enabled=true", "devflow.requirement.api.enabled=true")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(com.yunect.devflow.requirement.api.RequirementChangePort.class));
    }
    @Test void assemblesReleaseRoutesOnlyWithProjectAndReleaseEnabled() {
        var runner = new ApplicationContextRunner().withUserConfiguration(TenantModuleCoreRoutingConfiguration.class)
                .withPropertyValues("devflow.data-isolation.mode=tenant-module")
                .withBean(TenantModuleDataSources.class, () -> new TenantModuleDataSources(Map.of()))
                .withBean(TenantRegistryPort.class, () -> id -> Optional.empty())
                .withBean(TenantMembershipPort.class, () -> (subject, tenant) -> false)
                .withBean(TenantAdministrationPort.class, () -> (actor, tenant) -> {});
        runner.withPropertyValues("devflow.modules.release.enabled=true")
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean(com.yunect.devflow.release.api.ReleaseReviewPort.class)
                        .doesNotHaveBean(com.yunect.devflow.release.api.ReleaseAssignmentPort.class));
        runner.withPropertyValues("devflow.modules.release.enabled=true", "devflow.project.api.enabled=true")
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(com.yunect.devflow.release.api.ReleaseReviewPort.class)
                        .hasSingleBean(com.yunect.devflow.release.api.ReleaseAssignmentPort.class));
    }
}
