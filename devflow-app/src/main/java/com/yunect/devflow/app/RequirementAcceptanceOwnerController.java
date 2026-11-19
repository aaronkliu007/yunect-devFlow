package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementAcceptanceOwnerService;
import com.yunect.devflow.security.api.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/acceptance-owner")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementAcceptanceOwnerController {
 private final ProjectContextFactory contexts;private final RequirementAcceptanceOwnerService owners;
 public RequirementAcceptanceOwnerController(ProjectContextFactory contexts,RequirementAcceptanceOwnerService owners){this.contexts=contexts;this.owners=owners;}
 public record Input(long expectedRequirementVersion,long expectedRevision,UUID requestId,String issuer,String subject){}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 @GetMapping public ApiResponse<RequirementAcceptanceOwner> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId){var p=project(tenantId,projectId);return ApiResponse.success(owners.get(contexts.forProject(auth,p),p,requirementId));}
 @PutMapping public ApiResponse<RequirementAcceptanceOwner> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestBody Input input){if((input.issuer()==null)!=(input.subject()==null))throw new IllegalArgumentException("incomplete owner");var p=project(tenantId,projectId);return ApiResponse.success(owners.change(contexts.forProject(auth,p),p,requirementId,input.expectedRequirementVersion(),input.expectedRevision(),input.requestId(),input.issuer()==null?null:new SubjectRef(input.issuer(),input.subject(),true)));}
 @GetMapping("/history") public ApiResponse<RequirementAcceptanceOwnerHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(owners.history(contexts.forProject(auth,p),p,requirementId,before,limit));}
 @GetMapping("/mine") public ApiResponse<RequirementAcceptanceWorkPage.Item> mine(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId){var p=project(tenantId,projectId);return ApiResponse.success(owners.mineOne(contexts.forProject(auth,p),p,requirementId));}

}
