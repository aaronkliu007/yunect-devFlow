package com.yunect.devflow.app;

import com.yunect.devflow.code.internal.CodeReferenceService;
import com.yunect.devflow.code.internal.GitLabAutoLinkRunner;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.security.api.SubjectRef;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
@ConditionalOnProperty(prefix = "devflow.gitlab.auto-link", name = "enabled", havingValue = "true")
class GitLabAutoLinkSchedulerConfiguration {
    private static final Logger LOG = LoggerFactory.getLogger(GitLabAutoLinkSchedulerConfiguration.class);
    private final GitLabAutoLinkRunner runner;

    @org.springframework.beans.factory.annotation.Autowired
    GitLabAutoLinkSchedulerConfiguration(DataSource dataSource, ProjectAccessPort access, org.springframework.beans.factory.ObjectProvider<CodeReferenceService> references, org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.workitem.api.WorkItemQueryService> workItems, org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.requirement.api.RequirementReadPort> requirements, org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.test.api.TestCaseSearchPort> cases, org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.design.api.DesignArtifactSearchPort> designs, Environment env) {
        this(dataSource,access,references.getIfAvailable(),workItems.getIfAvailable(),requirements,cases,designs,env);
    }

    GitLabAutoLinkSchedulerConfiguration(DataSource dataSource, ProjectAccessPort access, CodeReferenceService references, com.yunect.devflow.workitem.api.WorkItemQueryService workItems, org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.requirement.api.RequirementReadPort> requirements, org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.test.api.TestCaseSearchPort> cases, org.springframework.beans.factory.ObjectProvider<com.yunect.devflow.design.api.DesignArtifactSearchPort> designs, Environment env) {
        var identity = new SubjectRef(env.getRequiredProperty("devflow.gitlab.auto-link.issuer"), env.getRequiredProperty("devflow.gitlab.auto-link.subject"), true);
        runner = new GitLabAutoLinkRunner(dataSource, access, references, identity, (actor, project, type, number) -> {
            if (type.equals("REQ")) { var service = requirements.getIfAvailable(); if(service==null) throw new IllegalStateException("requirement module unavailable"); return service.findByPublicNumber(actor,project,number); }
            if (type.equals("CASE")) { var service = cases.getIfAvailable(); if(service==null) throw new IllegalStateException("test module unavailable"); return service.findByPublicNumber(actor,project,number); }
            if (type.equals("DESIGN")) { var service=designs.getIfAvailable(); if(service==null) throw new IllegalStateException("design module unavailable"); return service.findByPublicNumber(actor,project,number); }
            if(workItems==null) throw new IllegalStateException("work item module unavailable");
            var id = workItems.findByPublicNumber(actor, project, number);
            var item = workItems.get(actor, project, id);
            var expected = type.equals("BUG") ? com.yunect.devflow.workitem.api.WorkItemType.DEFECT : com.yunect.devflow.workitem.api.WorkItemType.TASK;
            if (item.type() != expected) throw new IllegalArgumentException("work item type mismatch");
            return id.value();
        });
    }

    @Scheduled(initialDelayString = "${devflow.gitlab.auto-link.initial-delay:PT1M}", fixedDelayString = "${devflow.gitlab.auto-link.interval:PT1M}")
    void link() {
        var result = runner.run(50);
        if (result.attempted() > 0) LOG.info("GitLab automatic links attempted={} linked={} unresolved={} retry={}", result.attempted(), result.linked(), result.unresolved(), result.retry());
    }
}
