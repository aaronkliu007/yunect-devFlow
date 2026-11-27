package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.*;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/capacity-snapshots")
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true'")
public final class ProjectCapacitySnapshotPolicyController {
 private final ProjectContextFactory contexts;private final ProjectCapacitySnapshotPolicyPort policies;private final ProjectCapacitySnapshotAttemptsPort attempts;
 public record View(ProjectCapacitySnapshotPolicyPort.Policy policy){}
 public record Input(UUID requestId,long expectedRevision,boolean enabled){}
 public ProjectCapacitySnapshotPolicyController(ProjectContextFactory contexts,ProjectCapacitySnapshotPolicyPort policies,ProjectCapacitySnapshotAttemptsPort attempts){this.contexts=contexts;this.policies=policies;this.attempts=attempts;}
 @GetMapping("/policy") public ApiResponse<View> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(new View(policies.get(contexts.forProject(auth,project),project)));}
 @PutMapping("/policy") public ApiResponse<ProjectCapacitySnapshotPolicyPort.Policy> save(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){if(input==null)throw new IllegalArgumentException("input required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(policies.save(contexts.forProject(auth,project),project,input.requestId(),input.expectedRevision(),input.enabled()));}
 @GetMapping("/attempts") public ApiResponse<ProjectCapacitySnapshotAttemptsPort.Page> attempts(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam LocalDate date){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(attempts.list(contexts.forProject(auth,project),project,date));}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(IllegalStateException.class) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
