package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.release.api.ReleaseAssignmentPort;
import java.util.UUID;
import java.time.LocalDate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}")
@ConditionalOnExpression("'${devflow.modules.release.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class ReleaseAssignmentController {
 private final ProjectContextFactory contexts;private final ReleaseAssignmentPort assignments;
 public ReleaseAssignmentController(ProjectContextFactory contexts,ReleaseAssignmentPort assignments){this.contexts=contexts;this.assignments=assignments;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record AssignInput(UUID id,Long versionRevision,String reviewerIssuer,String reviewerSubject,String instructions,String basis,LocalDate dueDate){}
 public record ResponseInput(UUID requestId,String outcome,String rationale){}
 public record CancelInput(UUID requestId){}
 public record DispositionQuery(java.util.List<UUID> ids){}
 public record DispositionInput(UUID requestId,Long expectedRevision,Boolean handled){}
 @PostMapping("/review-assignments/mine/dispositions") public ApiResponse<java.util.Map<UUID,ReleaseAssignmentPort.Disposition>> dispositions(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody DispositionQuery input){if(input==null)throw new IllegalArgumentException("ids required");var p=project(tenantId,projectId);return ApiResponse.success(assignments.myDispositions(contexts.forProject(auth,p),p,input.ids()));}
 @PostMapping("/review-assignments/mine/{id}/disposition") public ApiResponse<ReleaseAssignmentPort.Disposition> disposition(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody DispositionInput input){if(input==null||input.expectedRevision()==null||input.handled()==null)throw new IllegalArgumentException("handling state required");var p=project(tenantId,projectId);return ApiResponse.success(assignments.setMyDisposition(contexts.forProject(auth,p),p,id,input.expectedRevision(),input.handled(),input.requestId()));}
 @GetMapping("/versions/{versionId}/review-summary") public ApiResponse<ReleaseAssignmentPort.Summary> summary(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId){var p=project(tenantId,projectId);return ApiResponse.success(assignments.summary(contexts.forProject(auth,p),p,versionId));}
 @GetMapping("/versions/{versionId}/review-assignments") public ApiResponse<ReleaseAssignmentPort.Page> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="20") int limit){var p=project(tenantId,projectId);return ApiResponse.success(assignments.forVersion(contexts.forProject(auth,p),p,versionId,before,limit));}
 @PostMapping("/versions/{versionId}/review-assignments") public ApiResponse<ReleaseAssignmentPort.Assignment> assign(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@RequestBody AssignInput input){if(input==null||input.versionRevision()==null)throw new IllegalArgumentException("invalid assignment");var p=project(tenantId,projectId);return ApiResponse.success(assignments.assign(contexts.forProject(auth,p),p,versionId,input.versionRevision(),input.id(),input.reviewerIssuer(),input.reviewerSubject(),input.instructions()==null?"":input.instructions(),input.basis()==null?"":input.basis(),input.dueDate()));}
 @GetMapping("/review-assignments/{id}") public ApiResponse<ReleaseAssignmentPort.Assignment> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(assignments.get(contexts.forProject(auth,p),p,id));}
 @PostMapping("/review-assignments/{id}/response") public ApiResponse<ReleaseAssignmentPort.Assignment> respond(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody ResponseInput input){if(input==null)throw new IllegalArgumentException("invalid response");var p=project(tenantId,projectId);return ApiResponse.success(assignments.respond(contexts.forProject(auth,p),p,id,input.requestId(),input.outcome(),input.rationale()));}
 @PostMapping("/review-assignments/{id}/cancel") public ApiResponse<ReleaseAssignmentPort.Assignment> cancel(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody CancelInput input){if(input==null)throw new IllegalArgumentException("invalid cancel");var p=project(tenantId,projectId);return ApiResponse.success(assignments.cancel(contexts.forProject(auth,p),p,id,input.requestId()));}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(IllegalStateException.class) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
