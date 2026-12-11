package com.yunect.devflow.app;
import com.yunect.devflow.baseline.api.ProjectBaselineConflictException;
import com.yunect.devflow.baseline.api.ProjectBaselinePort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementChange;
import com.yunect.devflow.requirement.api.RequirementChangePort;
import com.yunect.devflow.requirement.internal.*;
import com.yunect.devflow.security.api.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/changes")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.modules.baseline.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class RequirementChangeController {
 private final ProjectContextFactory contexts;private final RequirementChangePort changes;private final ProjectBaselinePort baselines;private final ProjectAccessPort access;
 public RequirementChangeController(ProjectContextFactory contexts,RequirementChangePort changes,ProjectBaselinePort baselines,ProjectAccessPort access){this.contexts=contexts;this.changes=changes;this.baselines=baselines;this.access=access;}
 public record Input(UUID id,long requirementVersion,String description,String approvalReference,BigDecimal deltaPersonDays){}
 public record CancelInput(UUID requestId,String reason){}
 public record CompleteInput(UUID requestId,String note){}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 @GetMapping public ApiResponse<List<RequirementChange>> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId){var p=project(tenantId,projectId);return ApiResponse.success(changes.list(contexts.forProject(auth,p),p,requirementId));}
 @PostMapping public ApiResponse<RequirementChange> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestBody Input input){var p=project(tenantId,projectId);return ApiResponse.success(changes.create(contexts.forProject(auth,p),p,requirementId,input.id(),input.requirementVersion(),input.description(),input.approvalReference(),input.deltaPersonDays()));}
 @PostMapping("/{id}/complete") public ApiResponse<RequirementChange> complete(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@PathVariable UUID id,@RequestBody CompleteInput input){var p=project(tenantId,projectId);var actor=contexts.forProject(auth,p);var existing=changes.get(actor,p,id);if(!existing.requirementId().equals(requirementId))throw new RequirementConflictException();return ApiResponse.success(changes.complete(actor,p,id,input.requestId(),input.note()));}
 @PostMapping("/{id}/cancel") public ApiResponse<RequirementChange> cancel(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@PathVariable UUID id,@RequestBody CancelInput input){var p=project(tenantId,projectId);var actor=contexts.forProject(auth,p);var existing=changes.get(actor,p,id);if(!existing.requirementId().equals(requirementId))throw new RequirementConflictException();return ApiResponse.success(changes.cancel(actor,p,id,input.requestId(),input.reason()));}
 @PostMapping("/{id}/start") public ApiResponse<RequirementChange> start(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@PathVariable UUID id){var p=project(tenantId,projectId);var actor=contexts.forProject(auth,p);var existing=changes.get(actor,p,id);if(!existing.requirementId().equals(requirementId))throw new RequirementConflictException();if(existing.deltaPersonDays().signum()!=0){access.requireAccess(actor,p,ProjectAction.VIEW_PROJECT_BASELINE);access.requireAccess(actor,p,ProjectAction.MANAGE_PROJECT_BASELINE);if(baselines.get(actor,p)==null)throw new ProjectBaselineConflictException();if(existing.status().equals("PENDING")){var current=baselines.ledger(actor,p,null,1).currentPersonDays();if(current==null)throw new ProjectBaselineConflictException();var next=current.add(existing.deltaPersonDays());if(next.signum()<0||next.precision()>14)throw new ProjectBaselineConflictException();}}var started=changes.start(actor,p,id);if(!started.baselinePosted()){if(started.deltaPersonDays().signum()!=0)baselines.recordConfirmedChange(actor,p,id,started.deltaPersonDays(),started.approvalReference(),started.description());started=changes.markPosted(actor,p,id);}return ApiResponse.success(started);}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler({ProjectBaselineConflictException.class,RequirementConflictException.class}) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
