package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemIterationService;
import com.yunect.devflow.security.api.TenantId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/{itemId}/iteration")
@ConditionalOnExpression("'${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class WorkItemIterationController {
 private final ProjectContextFactory contexts;private final WorkItemIterationService targets;
 public WorkItemIterationController(ProjectContextFactory contexts,WorkItemIterationService targets){this.contexts=contexts;this.targets=targets;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record Input(long expectedItemRevision,long expectedLinkRevision,UUID requestId,UUID targetId,Long targetRevision){}
 @GetMapping public ApiResponse<WorkItemIteration> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId){var p=project(tenantId,projectId);return ApiResponse.success(targets.get(contexts.forProject(auth,p),p,new WorkItemId(itemId)));}
 @PutMapping public ApiResponse<WorkItemIteration> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId,@RequestBody Input input){var p=project(tenantId,projectId);return ApiResponse.success(targets.change(contexts.forProject(auth,p),p,new WorkItemId(itemId),input.expectedItemRevision(),input.expectedLinkRevision(),input.requestId(),input.targetId(),input.targetRevision()));}
 @GetMapping("/history") public ApiResponse<WorkItemIterationHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(targets.history(contexts.forProject(auth,p),p,new WorkItemId(itemId),before,limit));}
}
