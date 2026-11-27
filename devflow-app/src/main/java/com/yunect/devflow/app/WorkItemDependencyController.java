package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemDependencyService;
import java.util.UUID;
import java.time.LocalDateTime;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/{id}/dependencies")
@ConditionalOnProperty(prefix="devflow.work-item.api",name="enabled",havingValue="true")
public final class WorkItemDependencyController {
 private final ProjectContextFactory contexts;private final WorkItemDependencyService dependencies;
 public WorkItemDependencyController(ProjectContextFactory contexts,WorkItemDependencyService dependencies){this.contexts=contexts;this.dependencies=dependencies;}
 public record Change(UUID requestId,UUID prerequisiteId,Boolean add){}
 @GetMapping public ApiResponse<WorkItemPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(defaultValue="true") boolean prerequisites,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(dependencies.list(contexts.forProject(auth,project),project,new WorkItemId(id),prerequisites,after,limit));}
 @GetMapping("/history") public ApiResponse<WorkItemDependencyService.HistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) LocalDateTime beforeAt,@RequestParam(required=false) UUID beforeRequest,@RequestParam(defaultValue="50") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(dependencies.history(contexts.forProject(auth,project),project,new WorkItemId(id),beforeAt,beforeRequest,limit));}
 @PostMapping public ApiResponse<Boolean> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody Change input){if(input.prerequisiteId()==null||input.add()==null)throw new IllegalArgumentException("dependency fields required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(dependencies.change(contexts.forProject(auth,project),project,new WorkItemId(id),new WorkItemId(input.prerequisiteId()),input.requestId(),input.add()));}
}
