package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectAccessPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration(proxyBeanMethods=false)
@ConditionalOnExpression("'${devflow.data-isolation.mode:shared}' == 'tenant-module' && '${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true'")
class TenantGitLabWebhookConfiguration {
 @Bean FilterRegistrationBean<GitLabWebhookFilter> tenantGitLabWebhookFilter(TenantModuleDataSources sources,ProjectAccessPort access){
  var registration=new FilterRegistrationBean<>(new GitLabWebhookFilter(new TenantScopedGitLabWebhook(sources,access)));
  registration.addUrlPatterns("/hooks/gitlab/*");registration.setName("tenantGitLabWebhookFilter");registration.setOrder(Ordered.HIGHEST_PRECEDENCE+10);return registration;
 }
}
