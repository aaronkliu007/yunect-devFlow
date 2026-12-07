package com.yunect.devflow.app;
import com.yunect.devflow.code.internal.*;
import com.yunect.devflow.project.api.ProjectAccessPort;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.*;
import org.springframework.core.Ordered;
@Configuration(proxyBeanMethods=false)
@ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true' && '${devflow.data-isolation.mode:shared}' == 'shared'")
public class GitLabWebhookConfiguration {
 @Bean GitLabBindingService gitLabBindings(DataSource ds,ProjectAccessPort access){CodeReferenceSchemaMigrator.migrate(ds);return new GitLabBindingService(ds,access);}
 @Bean GitLabPushIngestor gitLabPushIngestor(DataSource ds,ProjectAccessPort access){CodeReferenceSchemaMigrator.migrate(ds);return new GitLabPushIngestor(ds,access);}
 @Bean GitLabEventQuery gitLabEventQuery(DataSource ds,ProjectAccessPort access){CodeReferenceSchemaMigrator.migrate(ds);return new GitLabEventQuery(ds,access);}
 @Bean GitLabPipelineEvents gitLabPipelineEvents(DataSource ds,ProjectAccessPort access){CodeReferenceSchemaMigrator.migrate(ds);return new GitLabPipelineEvents(ds,access);}
 @Bean FilterRegistrationBean<GitLabWebhookFilter> gitLabWebhookFilter(GitLabBindingService bindings,GitLabPushIngestor ingest,GitLabPipelineEvents pipelines){var registration=new FilterRegistrationBean<>(new GitLabWebhookFilter(bindings,ingest,pipelines));registration.addUrlPatterns("/hooks/gitlab/*");registration.setName("gitLabWebhookFilter");registration.setOrder(Ordered.HIGHEST_PRECEDENCE+10);return registration;}
}
