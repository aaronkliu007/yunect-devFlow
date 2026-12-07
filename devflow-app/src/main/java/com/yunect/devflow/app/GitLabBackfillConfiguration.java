package com.yunect.devflow.app;

import com.yunect.devflow.code.internal.GitLabBackfillService;
import com.yunect.devflow.project.api.ProjectAccessPort;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods=false)
@ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true' && '${devflow.gitlab.backfill.enabled:false}' == 'true'")
class GitLabBackfillConfiguration {
 @Bean GitLabBackfillService.Source gitLabCompareSource(Environment env){return new GitLabCompareSource(env.getRequiredProperty("devflow.gitlab.backfill.base-url"),env.getRequiredProperty("devflow.gitlab.backfill.token"),env.getProperty("devflow.gitlab.backfill.allow-http",Boolean.class,false));}
 @Bean @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="devflow.data-isolation",name="mode",havingValue="shared",matchIfMissing=true)
 GitLabBackfillService gitLabBackfillService(DataSource ds,ProjectAccessPort access,GitLabBackfillService.Source source){return new GitLabBackfillService(ds,access,source);}
 @Bean @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="devflow.data-isolation",name="mode",havingValue="tenant-module")
 TenantScopedGitLabBackfill tenantGitLabBackfill(TenantModuleDataSources sources,ProjectAccessPort access,GitLabBackfillService.Source source){return new TenantScopedGitLabBackfill(sources,access,source);}
}
