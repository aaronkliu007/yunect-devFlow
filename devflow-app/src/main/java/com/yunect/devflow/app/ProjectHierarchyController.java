package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/hierarchy")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.authorization.mode:memory}' == 'database'")
public final class ProjectHierarchyController {
 private final ProjectContextFactory contexts;private final ProjectHierarchyPort hierarchy;
 public ProjectHierarchyController(ProjectContextFactory contexts,ProjectHierarchyPort hierarchy){this.contexts=contexts;this.hierarchy=hierarchy;}
 public record UpdateInput(String parentId,Long expectedRevision,UUID requestId) {}
 @GetMapping public ApiResponse<ProjectHierarchyPort.Parent> parent(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var child=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(hierarchy.parent(contexts.forProject(auth,child),child));}
 @GetMapping("/children") public ApiResponse<ProjectHierarchyPort.ChildrenPage> children(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) String after,@RequestParam(defaultValue="50") int limit){var parent=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(hierarchy.children(contexts.forProject(auth,parent),parent,after,limit));}
 @PutMapping public ApiResponse<ProjectHierarchyPort.Parent> update(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody UpdateInput input){if(input.expectedRevision()==null || input.requestId()==null || input.parentId()!=null && input.parentId().isBlank())throw new IllegalArgumentException("revision and request required");var child=new ProjectRef(new TenantId(tenantId),projectId);var parent=input.parentId()==null?null:new ProjectRef(child.tenantId(),input.parentId());return ApiResponse.success(hierarchy.setParent(contexts.forProject(auth,child),child,parent,input.expectedRevision(),input.requestId()));}
}
