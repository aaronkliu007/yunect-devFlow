package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import java.util.UUID;
import java.time.LocalDate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/{id}/returns")
@ConditionalOnExpression("'${devflow.work-item.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.authorization.mode:memory}' == 'database' && '${devflow.modules.work-item.enabled:true}' == 'true'")
public final class WorkItemReturnController {
 private final ProjectContextFactory contexts;private final WorkItemReturnPort returns;
 public WorkItemReturnController(ProjectContextFactory contexts,WorkItemReturnPort returns){this.contexts=contexts;this.returns=returns;}
 public record Input(long expectedVersion,String recipientIssuer,String recipientSubject,String reason,String expectation,LocalDate expectedResponseBy,UUID requestId,String kind) {}
 @PostMapping public ApiResponse<WorkItemReturnPort.Receipt> submit(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody Input input){if(input==null || input.recipientIssuer()==null || input.recipientSubject()==null)throw new IllegalArgumentException("recipient required");var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(auth,project);var item=new WorkItemId(id);var recipient=new SubjectRef(input.recipientIssuer(),input.recipientSubject(),true);if("TRANSFER".equals(input.kind()))return ApiResponse.success(returns.transferTo(actor,project,item,input.expectedVersion(),recipient,input.reason(),input.expectation(),input.expectedResponseBy(),input.requestId()));if(input.kind()!=null && !"RETURN".equals(input.kind()))throw new IllegalArgumentException("invalid handoff kind");return ApiResponse.success(returns.returnTo(actor,project,item,input.expectedVersion(),recipient,input.reason(),input.expectation(),input.expectedResponseBy(),input.requestId()));}
 @GetMapping("/availability") public ApiResponse<WorkItemReturnPort.Availability> availability(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(returns.availability(contexts.forProject(auth,project),project,new WorkItemId(id)));}
 @GetMapping public ApiResponse<WorkItemReturnPort.Page> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="20") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(returns.history(contexts.forProject(auth,project),project,new WorkItemId(id),before,limit));}
}
