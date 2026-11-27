package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-item-workflows/{type}")
@ConditionalOnExpression("'${devflow.authorization.mode:memory}' == 'database' && ${devflow.work-item.api.enabled:false} && ${devflow.modules.work-item.enabled:true}")
public final class WorkItemWorkflowController {
 private final ProjectContextFactory contexts;private final WorkItemWorkflowPort rules;
 public WorkItemWorkflowController(ProjectContextFactory contexts,WorkItemWorkflowPort rules){this.contexts=contexts;this.rules=rules;}
 public record UpdateInput(Long expectedRevision,UUID requestId,Set<WorkItemWorkflowPort.Edge> edges){}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 @GetMapping public ApiResponse<WorkItemWorkflowPort.Snapshot> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable WorkItemType type){var p=project(tenantId,projectId);return ApiResponse.success(rules.get(contexts.forProject(auth,p),p,type));}
 @PutMapping public ApiResponse<Long> update(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable WorkItemType type,@RequestBody UpdateInput input){if(input.expectedRevision()==null||input.requestId()==null||input.edges()==null)throw new IllegalArgumentException("workflow fields required");var p=project(tenantId,projectId);return ApiResponse.success(rules.update(contexts.forProject(auth,p),p,type,input.expectedRevision(),input.requestId(),input.edges()));}
 @GetMapping("/history") public ApiResponse<List<WorkItemWorkflowPort.Event>> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable WorkItemType type,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(rules.history(contexts.forProject(auth,p),p,type,limit));}
 @GetMapping("/history/page") public ApiResponse<WorkItemWorkflowPort.HistoryPage> historyPage(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable WorkItemType type,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(rules.historyPage(contexts.forProject(auth,p),p,type,before,limit));}
}
