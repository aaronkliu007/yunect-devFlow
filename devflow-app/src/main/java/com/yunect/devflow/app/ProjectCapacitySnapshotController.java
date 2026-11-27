package com.yunect.devflow.app;
import com.yunect.devflow.capacity.api.ProjectCapacitySnapshotPort;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import java.time.LocalDate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/capacity-snapshots")
@ConditionalOnExpression("'${devflow.modules.capacity.enabled:false}' == 'true' && '${devflow.modules.time.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.capacity.snapshot.enabled:false}' == 'true'")
public final class ProjectCapacitySnapshotController {
 private final ProjectContextFactory contexts;private final ProjectCapacitySnapshotPort snapshots;
 public record View(ProjectCapacitySnapshotPort.Snapshot snapshot){}
 public ProjectCapacitySnapshotController(ProjectContextFactory contexts,ProjectCapacitySnapshotPort snapshots){this.contexts=contexts;this.snapshots=snapshots;}
 @GetMapping public ApiResponse<View> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam LocalDate date){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(new View(snapshots.get(contexts.forProject(auth,project),project,date)));}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
}
