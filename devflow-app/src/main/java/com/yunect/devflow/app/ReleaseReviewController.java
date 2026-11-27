package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.release.api.ReleaseReviewPort;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/versions/{versionId}/reviews")
@ConditionalOnExpression("'${devflow.modules.release.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class ReleaseReviewController {
 private final ProjectContextFactory contexts;private final ReleaseReviewPort reviews;
 public ReleaseReviewController(ProjectContextFactory contexts,ReleaseReviewPort reviews){this.contexts=contexts;this.reviews=reviews;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record Input(UUID requestId,Long versionRevision,String outcome,String rationale,String evidence){}
 @GetMapping public ApiResponse<ReleaseReviewPort.Page> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="20") int limit){var p=project(tenantId,projectId);return ApiResponse.success(reviews.list(contexts.forProject(auth,p),p,versionId,before,limit));}
 @PostMapping public ApiResponse<ReleaseReviewPort.Review> record(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@RequestBody Input input){if(input==null||input.versionRevision()==null)throw new IllegalArgumentException("invalid review");var p=project(tenantId,projectId);return ApiResponse.success(reviews.record(contexts.forProject(auth,p),p,versionId,input.versionRevision(),input.requestId(),input.outcome(),input.rationale(),input.evidence()));}
 @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
 @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
 @ExceptionHandler(IllegalStateException.class) public ResponseEntity<Void> conflict(){return ResponseEntity.status(HttpStatus.CONFLICT).build();}
}
