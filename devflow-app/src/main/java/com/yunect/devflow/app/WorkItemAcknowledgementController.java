package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.*;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/{id}/acknowledgement")
@ConditionalOnExpression("'${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.authorization.mode:memory}' == 'database' && '${devflow.modules.work-item.enabled:true}' == 'true'")
public final class WorkItemAcknowledgementController {
 private final ProjectContextFactory contexts;private final WorkItemAcknowledgementPort acknowledgements;
 public WorkItemAcknowledgementController(ProjectContextFactory contexts,WorkItemAcknowledgementPort acknowledgements){this.contexts=contexts;this.acknowledgements=acknowledgements;}
 public record Input(long assignmentVersion,UUID requestId) {}
 @GetMapping public ApiResponse<WorkItemAcknowledgement> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(acknowledgements.current(contexts.forProject(auth,project),project,new WorkItemId(id)));}
 @GetMapping("/history") public ApiResponse<WorkItemAcknowledgementPort.HistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="20") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(acknowledgements.history(contexts.forProject(auth,project),project,new WorkItemId(id),before,limit));}
 @PostMapping public ApiResponse<WorkItemAcknowledgement> acknowledge(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody Input input){if(input==null)throw new IllegalArgumentException("request required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(acknowledgements.acknowledge(contexts.forProject(auth,project),project,new WorkItemId(id),input.assignmentVersion(),input.requestId()));}
}
