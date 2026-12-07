package com.yunect.devflow.app;

import com.yunect.devflow.code.internal.CodeReferenceService;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.test.api.TestCaseSearchPort;
import com.yunect.devflow.design.api.DesignArtifactSearchPort;
import java.util.Objects;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'tenant-module' && '${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true'")
@ConditionalOnProperty(prefix="devflow.gitlab.auto-link",name="enabled",havingValue="true")
class TenantGitLabAutoLinkSchedulerConfiguration {
 private static final org.slf4j.Logger LOG=LoggerFactory.getLogger(TenantGitLabAutoLinkSchedulerConfiguration.class);
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final ObjectProvider<WorkItemQueryService> workItems;
 private final ObjectProvider<RequirementReadPort> requirements;private final ObjectProvider<TestCaseSearchPort> cases;private final ObjectProvider<DesignArtifactSearchPort> designs;private final Environment env;
 TenantGitLabAutoLinkSchedulerConfiguration(TenantModuleDataSources sources,ProjectAccessPort access,ObjectProvider<WorkItemQueryService> workItems,ObjectProvider<RequirementReadPort> requirements,ObjectProvider<TestCaseSearchPort> cases,ObjectProvider<DesignArtifactSearchPort> designs,Environment env){this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);this.workItems=workItems;this.requirements=requirements;this.cases=cases;this.designs=designs;this.env=env;}
 @Scheduled(initialDelayString="${devflow.gitlab.auto-link.initial-delay:PT1M}",fixedDelayString="${devflow.gitlab.auto-link.interval:PT1M}")
 void link(){sources.codeSourcesForMaintenance().forEach((tenant,source)->{try{
  ProjectAccessPort scoped=(actor,project,action)->{if(!tenant.equals(project.tenantId()))throw new TenantAccessDeniedException("code store tenant mismatch");access.requireAccess(actor,project,action);};
  var items=workItems.getIfAvailable();var references=items==null?null:new CodeReferenceService(source,scoped,(actor,project,id)->items.get(actor,project,new WorkItemId(id)));
  new GitLabAutoLinkSchedulerConfiguration(source,scoped,references,items,requirements,cases,designs,env).link();
 }catch(RuntimeException failure){LOG.warn("GitLab automatic linking failed for a configured tenant store; will retry on the next run");}});}
}
