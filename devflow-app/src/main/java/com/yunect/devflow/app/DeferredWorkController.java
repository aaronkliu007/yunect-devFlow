package com.yunect.devflow.app;

import com.yunect.devflow.personal.api.DeferredWorkPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.workitem.api.*;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/my/deferred-work-items")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.modules.personal-workbench.enabled:false}' == 'true'")
public final class DeferredWorkController {
 private final OidcContextFactory identities;private final ProjectContextFactory contexts;private final WorkItemQueryService items;private final DeferredWorkPort deferred;
 public DeferredWorkController(OidcContextFactory identities,ProjectContextFactory contexts,WorkItemQueryService items,DeferredWorkPort deferred){this.identities=identities;this.contexts=contexts;this.items=items;this.deferred=deferred;}
 public record Input(Boolean deferred,UUID requestId,java.time.LocalDate resumeOn) {public Input(Boolean deferred,UUID requestId){this(deferred,requestId,null);}}
 @PutMapping("/{tenant}/{project}/{id}") public ApiResponse<Boolean> set(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID id,@RequestBody Input input){
  if(input==null || input.deferred()==null || input.requestId()==null)throw new IllegalArgumentException("request required");var ref=new ProjectRef(new TenantId(tenant),project);var actor=identities.authenticatedSubject(auth);var item=items.get(contexts.forProject(auth,ref),ref,new WorkItemId(id));if(!actor.issuer().equals(item.assigneeIssuer()) || !actor.subject().equals(item.assigneeSubject()))throw new ProjectAccessDeniedException("not assigned");if(input.resumeOn()==null)deferred.set(actor,tenant,project,id,input.requestId(),input.deferred());else deferred.set(actor,tenant,project,id,input.requestId(),input.deferred(),input.resumeOn());return ApiResponse.success(input.deferred());
 }
}
