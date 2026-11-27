package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.ProjectCapacityPlanPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/capacity-plans")
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class ProjectCapacityPlanController {
 private final ProjectContextFactory contexts;private final ProjectCapacityPlanPort plans;
 public ProjectCapacityPlanController(ProjectContextFactory contexts,ProjectCapacityPlanPort plans){this.contexts=contexts;this.plans=plans;}
 public record Input(UUID requestId,long expectedVersion,String issuer,String subject,LocalDate date,BigDecimal hours,String note){}
 @GetMapping public ApiResponse<ProjectCapacityPlanPort.Page> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam LocalDate date){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(plans.list(contexts.forProject(auth,project),project,date));}
 @GetMapping("/history") public ApiResponse<ProjectCapacityPlanPort.Page> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam LocalDate date,@RequestParam String issuer,@RequestParam String subject){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(plans.history(contexts.forProject(auth,project),project,new SubjectRef(issuer,subject,true),date));}
 @PutMapping public ApiResponse<ProjectCapacityPlanPort.Plan> save(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){if(input==null)throw new IllegalArgumentException("input required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(plans.save(contexts.forProject(auth,project),project,new SubjectRef(input.issuer(),input.subject(),true),input.date(),input.requestId(),input.expectedVersion(),input.hours(),input.note()));}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler({IllegalStateException.class,DuplicateKeyException.class}) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
}
