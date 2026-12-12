package com.yunect.devflow.app;

import com.yunect.devflow.module.api.AssemblyPlan;
import com.yunect.devflow.workitem.api.InitialWorkItemCreationService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ManualCreationCapabilityTest {
    @Test void advertisesDiscussionSourceOnlyWhenIntegrationEnabled(){
        var env=new MockEnvironment().withProperty("devflow.project.api.enabled","true").withProperty("devflow.work-item.api.enabled","true");@SuppressWarnings("unchecked") ObjectProvider<InitialWorkItemCreationService> provider=mock(ObjectProvider.class);var config=new DevFlowCoreConfiguration();var plan=new AssemblyPlan(List.of());
        assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("msgflow-discussion-source"));
        env.setProperty("devflow.msgflow.open-api.enabled","true");assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("msgflow-discussion-source"));
        env.setProperty("devflow.msgflow.open-api.origin","https://msgflow.test");env.setProperty("devflow.msgflow.open-api.key","integration-test-key");assertTrue(config.assemblyStatus(plan,env,provider).capabilities().contains("msgflow-discussion-source"));
        env.setProperty("devflow.msgflow.open-api.enabled","invalid");assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("msgflow-discussion-source"));
    }
    @Test void advertisesGitLabAutomaticLinkConfigurationOnlyWhenEnabled(){
        var env=new MockEnvironment().withProperty("devflow.modules.code-reference.enabled","true").withProperty("devflow.project.api.enabled","true").withProperty("devflow.work-item.api.enabled","true").withProperty("devflow.gitlab.webhook.enabled","true");
        @SuppressWarnings("unchecked") ObjectProvider<InitialWorkItemCreationService> provider=mock(ObjectProvider.class);var config=new DevFlowCoreConfiguration();var plan=new AssemblyPlan(List.of());
        var off=config.assemblyStatus(plan,env,provider).capabilities();assertTrue(off.contains("gitlab-auto-link-status"));assertFalse(off.contains("gitlab-auto-link-configured"));
        env.setProperty("devflow.gitlab.auto-link.enabled","true");var on=config.assemblyStatus(plan,env,provider).capabilities();assertTrue(on.contains("gitlab-auto-link-configured"));
        env.setProperty("devflow.gitlab.webhook.enabled","false");assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("gitlab-auto-link-configured"));
    }
    @Test void codeIntegrationCanBeAssembledWithoutWorkItemModule(){
        var env=new MockEnvironment().withProperty("devflow.modules.code-reference.enabled","true").withProperty("devflow.modules.work-item.enabled","false").withProperty("devflow.modules.requirement.enabled","true").withProperty("devflow.project.api.enabled","true").withProperty("devflow.requirement.api.enabled","true").withProperty("devflow.gitlab.webhook.enabled","true").withProperty("devflow.gitlab.auto-link.enabled","true").withProperty("devflow.gitlab.backfill.enabled","true");var config=new DevFlowCoreConfiguration();var plan=config.assemblyPlan(config.productAssemblyPlanner(config.moduleAssemblyValidator()),env);assertTrue(plan.startupOrder().contains("code-reference"));assertFalse(plan.startupOrder().contains("work-item"));@SuppressWarnings("unchecked") ObjectProvider<InitialWorkItemCreationService> provider=mock(ObjectProvider.class);var capabilities=config.assemblyStatus(plan,env,provider).capabilities();assertTrue(capabilities.contains("business-code-api"));assertTrue(capabilities.contains("project-gitlab-webhook"));assertTrue(capabilities.contains("gitlab-auto-link-configured"));assertTrue(capabilities.contains("gitlab-push-backfill"));assertFalse(capabilities.contains("code-reference-api"));assertFalse(capabilities.contains("project-gitlab-event-link"));
    }
    @Test void advertisesBlockerResolutionOnlyWithWorkItemApi() {
        var env=new MockEnvironment();@SuppressWarnings("unchecked") ObjectProvider<InitialWorkItemCreationService> provider=mock(ObjectProvider.class);var config=new DevFlowCoreConfiguration();var plan=new AssemblyPlan(List.of());assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("work-item-resume-reason"));assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("work-item-status-retry"));env.setProperty("devflow.work-item.api.enabled","true");assertTrue(config.assemblyStatus(plan,env,provider).capabilities().contains("work-item-resume-reason"));assertTrue(config.assemblyStatus(plan,env,provider).capabilities().contains("work-item-status-retry"));
    }
    @Test void advertisesAttachmentCapabilitiesOnlyForEnabledTargetApis() {
        var env=new MockEnvironment().withProperty("devflow.modules.attachments.enabled","true");
        @SuppressWarnings("unchecked") ObjectProvider<InitialWorkItemCreationService> provider=mock(ObjectProvider.class);
        var config=new DevFlowCoreConfiguration();var plan=new AssemblyPlan(List.of());
        assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("work-item-attachments"));
        assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("requirement-attachments"));
        env.setProperty("devflow.work-item.api.enabled","true");assertTrue(config.assemblyStatus(plan,env,provider).capabilities().contains("work-item-attachments"));
        env.setProperty("devflow.requirement.api.enabled","true");assertTrue(config.assemblyStatus(plan,env,provider).capabilities().contains("requirement-attachments"));
        env.setProperty("devflow.modules.attachments.enabled","false");assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("work-item-attachments"));assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("requirement-attachments"));
    }
    @Test void advertisesSourceBoundCreationOnlyWhenTheAdapterExists() {
        var env=new MockEnvironment().withProperty("devflow.requirement.api.enabled","true").withProperty("devflow.work-item.api.enabled","true");
        @SuppressWarnings("unchecked") ObjectProvider<InitialWorkItemCreationService> provider=mock(ObjectProvider.class);
        var config=new DevFlowCoreConfiguration();var plan=new AssemblyPlan(List.of());
        assertFalse(config.assemblyStatus(plan,env,provider).capabilities().contains("manual-task-source-bound"));
        when(provider.getIfAvailable()).thenReturn(mock(InitialWorkItemCreationService.class));
        assertTrue(config.assemblyStatus(plan,env,provider).capabilities().contains("manual-task-source-bound"));
    }
}
