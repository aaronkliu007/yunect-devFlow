package com.yunect.devflow.app;
import com.yunect.devflow.code.internal.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.security.api.*;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.*;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnProperty(prefix="devflow.gitlab.auto-backfill",name="enabled",havingValue="true")
@ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'tenant-module'")
class TenantGitLabAutoBackfillConfiguration {
 private static final org.slf4j.Logger LOG=LoggerFactory.getLogger(TenantGitLabAutoBackfillConfiguration.class);
 private final TenantModuleDataSources sources;private final ProjectAccessPort access;private final GitLabBackfillService.Source compare;private final SubjectRef identity;
 TenantGitLabAutoBackfillConfiguration(TenantModuleDataSources sources,ProjectAccessPort access,GitLabBackfillService.Source compare,Environment env){this.sources=sources;this.access=access;this.compare=compare;this.identity=new SubjectRef(env.getRequiredProperty("devflow.gitlab.auto-backfill.issuer"),env.getRequiredProperty("devflow.gitlab.auto-backfill.subject"),true);}
 @Scheduled(initialDelayString="${devflow.gitlab.auto-backfill.initial-delay:PT1M}",fixedDelayString="${devflow.gitlab.auto-backfill.interval:PT1M}")
 void recover(){sources.codeSourcesForMaintenance().forEach((tenant,source)->{try{ProjectAccessPort scoped=(actor,project,action)->{if(!tenant.equals(project.tenantId()))throw new TenantAccessDeniedException("code store tenant mismatch");access.requireAccess(actor,project,action);};var result=new GitLabAutoBackfillRunner(source,new GitLabBackfillService(source,scoped,compare),identity).run(1);if(result.attempted()>0)LOG.info("GitLab automatic recovery attempted={} recovered={} retry={}",result.attempted(),result.recovered(),result.retry());}catch(RuntimeException failure){LOG.warn("GitLab recovery failed for a configured tenant store; will retry on the next run");}});}
}
