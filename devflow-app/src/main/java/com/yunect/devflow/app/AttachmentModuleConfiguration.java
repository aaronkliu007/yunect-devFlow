package com.yunect.devflow.app;

import com.yunect.devflow.attachment.internal.RequirementAttachmentService;
import com.yunect.devflow.attachment.internal.TestExecutionEvidenceService;
import com.yunect.devflow.attachment.internal.WorkItemAttachmentService;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.test.api.TestExecutionReadPort;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Shared-database wiring of the optional attachment module.
 *
 * <p>Extracted from {@link DevFlowCoreConfiguration} as the first step of "one configuration per
 * module". Bean names, conditions and behaviour are unchanged.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(
        "'${devflow.modules.attachments.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
class AttachmentModuleConfiguration {

    @Bean
    @ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true'")
    RequirementAttachmentService requirementAttachments(
            DataSource dataSource,
            ProjectAccessPort access,
            RequirementReadPort requirements,
            Environment environment) {
        var storage = AttachmentStorageSettings.from(environment);
        return new RequirementAttachmentService(
                dataSource, storage.root(), storage.maxBytes(), access, requirements::getVersion);
    }

    @Bean
    @ConditionalOnExpression("'${devflow.modules.test-management.enabled:false}' == 'true'")
    TestExecutionEvidenceService testExecutionEvidence(
            DataSource dataSource,
            ProjectAccessPort access,
            TestExecutionReadPort executions,
            Environment environment) {
        var storage = AttachmentStorageSettings.from(environment);
        return new TestExecutionEvidenceService(
                dataSource,
                storage.root(),
                storage.maxBytes(),
                access,
                (actor, project, caseId, executionId) -> executions.getExecution(actor, project, caseId, executionId));
    }

    @Bean
    @ConditionalOnExpression("'${devflow.work-item.api.enabled:false}' == 'true'")
    WorkItemAttachmentService workItemAttachments(
            DataSource dataSource, ProjectAccessPort access, WorkItemQueryService workItems, Environment environment) {
        var storage = AttachmentStorageSettings.from(environment);
        return new WorkItemAttachmentService(
                dataSource,
                storage.root(),
                storage.maxBytes(),
                access,
                (actor, project, id) -> workItems.get(actor, project, new WorkItemId(id)));
    }
}
