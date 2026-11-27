package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/gitlab-auto-link-readiness")
@ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.gitlab.webhook.enabled:false}' == 'true'")
public final class GitLabAutoLinkReadinessController {
 private final ProjectContextFactory contexts;private final ProjectAccessPort access;private final Environment env;private final org.springframework.beans.factory.ListableBeanFactory beans;
 public GitLabAutoLinkReadinessController(ProjectContextFactory contexts,ProjectAccessPort access,Environment env,org.springframework.beans.factory.ListableBeanFactory beans){this.contexts=contexts;this.access=access;this.env=env;this.beans=beans;}
 public record Readiness(boolean enabled,Map<String,String> permissions,Map<String,String> sources){public Readiness{permissions=Map.copyOf(permissions);sources=Map.copyOf(sources);}}
 private String source(String property,Class<?>... required){if(!env.getProperty(property,Boolean.class,false))return "DISABLED";for(var type:required)if(beans.getBeanNamesForType(type,false,false).length==0)return "UNAVAILABLE";return "AVAILABLE";}
 private void requireManager(TrustedRequestContext caller,ProjectRef project){access.requireAccess(caller,project,ProjectAction.VIEW);access.requireAccess(caller,project,ProjectAction.MANAGE_PROJECT);}
 Readiness readiness(JwtAuthenticationToken auth,String tenant,String projectId){
  var project=new ProjectRef(new TenantId(tenant),projectId);var caller=contexts.forProject(auth,project);requireManager(caller,project);boolean enabled=env.getProperty("devflow.gitlab.auto-link.enabled",Boolean.class,false);var permissions=new LinkedHashMap<String,String>();
  if(enabled){var issuer=env.getProperty("devflow.gitlab.auto-link.issuer");var subject=env.getProperty("devflow.gitlab.auto-link.subject");TrustedRequestContext service=null;if(issuer!=null&&subject!=null&&!issuer.isBlank()&&!subject.isBlank()&&issuer.equals(issuer.strip())&&subject.equals(subject.strip()))service=new TrustedRequestContext(new SubjectRef(issuer,subject,true),project.tenantId(),"gitlab-readiness");
   for(var action:List.of(ProjectAction.VIEW,ProjectAction.UPDATE_WORK_ITEM,ProjectAction.EDIT_REQUIREMENT,ProjectAction.MANAGE_TEST_CASES)){String state="UNAVAILABLE";if(service!=null)try{access.requireAccess(service,project,action);state="GRANTED";}catch(ProjectAccessDeniedException|TenantAccessDeniedException|SecurityException denied){state="DENIED";}catch(RuntimeException unavailable){state="UNAVAILABLE";}permissions.put(action.name(),state);}}
  var sources=new LinkedHashMap<String,String>();if(enabled){var work=source("devflow.work-item.api.enabled",com.yunect.devflow.workitem.api.WorkItemQueryService.class,com.yunect.devflow.code.internal.CodeReferenceService.class);sources.put("TASK",work);sources.put("BUG",work);sources.put("REQ",source("devflow.requirement.api.enabled",com.yunect.devflow.requirement.api.RequirementReadPort.class));sources.put("CASE",source("devflow.modules.test-management.enabled",com.yunect.devflow.test.api.TestCaseSearchPort.class));sources.put("DESIGN",source("devflow.modules.design-artifact.enabled",com.yunect.devflow.design.api.DesignArtifactSearchPort.class));}requireManager(contexts.forProject(auth,project),project);return new Readiness(enabled,permissions,sources);
 }
 @GetMapping public ApiResponse<Readiness> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){return ApiResponse.success(readiness(auth,tenantId,projectId));}
}
