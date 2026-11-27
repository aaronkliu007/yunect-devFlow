package com.yunect.devflow.app;
import com.yunect.devflow.baseline.api.*;
import com.yunect.devflow.baseline.internal.JdbcProjectBaseline;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/baseline")
@ConditionalOnExpression("'${devflow.modules.baseline.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class ProjectBaselineController {
 private final ProjectContextFactory contexts;private final JdbcProjectBaseline baselines;
 public ProjectBaselineController(ProjectContextFactory contexts,JdbcProjectBaseline baselines){this.contexts=contexts;this.baselines=baselines;}
 public record Input(UUID id,BigDecimal initialPersonDays,String approvalReference,String note){}
 public record View(ProjectBaseline baseline){}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 @GetMapping public ApiResponse<View> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var p=project(tenantId,projectId);return ApiResponse.success(new View(baselines.get(contexts.forProject(auth,p),p)));}
 @GetMapping("/ledger") public ApiResponse<BaselineLedger> ledger(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(baselines.ledger(contexts.forProject(auth,p),p,before,limit));}
 @PostMapping public ApiResponse<ProjectBaseline> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){var p=project(tenantId,projectId);return ApiResponse.success(baselines.create(contexts.forProject(auth,p),p,input.id(),input.initialPersonDays(),input.approvalReference(),input.note()));}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(ProjectBaselineConflictException.class) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
