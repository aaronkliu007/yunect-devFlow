package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.requirement.api.*;
import com.yunect.devflow.requirement.internal.RequirementHierarchyService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{id}")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementHierarchyController {
 private final ProjectContextFactory contexts;private final RequirementHierarchyService tree;
 public RequirementHierarchyController(ProjectContextFactory contexts,RequirementHierarchyService tree){this.contexts=contexts;this.tree=tree;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record ParentInput(UUID requestId,long expectedRequirementRevision,long expectedLinkRevision,UUID parentId){}
 @GetMapping("/parent") public ApiResponse<RequirementParent> parent(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(tree.get(contexts.forProject(auth,p),p,id));}
 @GetMapping("/parent/detail") public ApiResponse<RequirementVersion> parentDetail(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(tree.parentDetail(contexts.forProject(auth,p),p,id));}
 @PutMapping("/parent") public ApiResponse<RequirementParent> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody ParentInput input){var p=project(tenantId,projectId);return ApiResponse.success(tree.change(contexts.forProject(auth,p),p,id,input.expectedRequirementRevision(),input.expectedLinkRevision(),input.requestId(),input.parentId()));}
 @GetMapping("/parent/history") public ApiResponse<RequirementHierarchyHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(tree.history(contexts.forProject(auth,p),p,id,before,limit));}
 @GetMapping("/children") public ApiResponse<RequirementChildPage> children(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(tree.children(contexts.forProject(auth,p),p,id,after,limit));}
}
