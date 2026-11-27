package com.yunect.devflow.app;
import com.yunect.devflow.design.api.*;
import com.yunect.devflow.design.internal.DesignArtifactService;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.SubjectRef;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/design-artifacts")
@ConditionalOnProperty(prefix="devflow.modules.design-artifact",name="enabled",havingValue="true")
public final class DesignArtifactController {
 private final ProjectContextFactory contexts;private final DesignArtifactService artifacts;
 public DesignArtifactController(ProjectContextFactory contexts,DesignArtifactService artifacts){this.contexts=contexts;this.artifacts=artifacts;}
 public record Input(UUID id,UUID requirementId,long requirementVersion,String title,String url,String notes){}
 public record Revision(long expectedVersion,UUID requirementId,long requirementVersion,String title,String url,String notes){}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 @GetMapping("/public-numbers") public ApiResponse<java.util.Map<UUID,Long>> publicNumbers(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam java.util.List<UUID> ids){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.publicNumbers(contexts.forProject(auth,p),p,ids));}
 @GetMapping("/{id}/current") public ApiResponse<DesignArtifactSearchPort.Hit> current(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.findCurrent(contexts.forProject(auth,p),p,id));}
 @GetMapping("/{id}/public-number") public ApiResponse<Long> publicNumber(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.publicNumber(contexts.forProject(auth,p),p,id));}
 @PostMapping public ApiResponse<DesignArtifactVersion> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.create(contexts.forProject(auth,p),p,input.id(),input.requirementId(),input.requirementVersion(),input.title(),input.url(),input.notes()));}
 @PutMapping("/{id}") public ApiResponse<DesignArtifactVersion> revise(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody Revision input){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.revise(contexts.forProject(auth,p),p,id,input.expectedVersion(),input.requirementId(),input.requirementVersion(),input.title(),input.url(),input.notes()));}
 @GetMapping public ApiResponse<DesignArtifactPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam UUID requirementId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="100") int limit){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.forRequirement(contexts.forProject(auth,p),p,requirementId,after,limit));}
 public record ReviewInput(UUID id,long artifactVersion,String reviewerIssuer,String reviewerSubject){}
 public record ReviewConclusionInput(UUID requestId,String decision,String notes){}
 public record ReviewCancelInput(UUID requestId,String reason){}
 public record ReviewTransferInput(UUID requestId,String reviewerIssuer,String reviewerSubject,String reason){}
 @PostMapping("/{id}/reviews") public ApiResponse<DesignReview> requestReview(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody ReviewInput input){var p=project(tenantId,projectId);if(input.reviewerIssuer()==null || input.reviewerSubject()==null)throw new IllegalArgumentException("reviewer required");return ApiResponse.success(artifacts.requestReview(contexts.forProject(auth,p),p,id,input.id(),input.artifactVersion(),new SubjectRef(input.reviewerIssuer(),input.reviewerSubject(),true)));}
 @GetMapping("/{id}/reviews") public ApiResponse<DesignReviewPage> reviewHistory(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="100") int limit){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.reviewHistory(contexts.forProject(auth,p),p,id,after,limit));}
 @GetMapping("/reviews/mine/{reviewId}") public ApiResponse<DesignReview> myReview(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID reviewId){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.myReview(contexts.forProject(auth,p),p,reviewId));}
 @PostMapping("/reviews/{reviewId}/conclusion") public ApiResponse<DesignReview> submitReview(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID reviewId,@RequestBody ReviewConclusionInput input){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.submitReview(contexts.forProject(auth,p),p,reviewId,input.requestId(),input.decision(),input.notes()));}
 @PostMapping("/reviews/{reviewId}/cancel") public ApiResponse<DesignReview> cancelReview(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID reviewId,@RequestBody ReviewCancelInput input){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.cancelReview(contexts.forProject(auth,p),p,reviewId,input.requestId(),input.reason()));}
 @PostMapping("/reviews/{reviewId}/transfer") public ApiResponse<DesignReview> transferReview(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID reviewId,@RequestBody ReviewTransferInput input){var p=project(tenantId,projectId);if(input.reviewerIssuer()==null || input.reviewerSubject()==null)throw new IllegalArgumentException("reviewer required");return ApiResponse.success(artifacts.transferReview(contexts.forProject(auth,p),p,reviewId,input.requestId(),new SubjectRef(input.reviewerIssuer(),input.reviewerSubject(),true),input.reason()));}
 @GetMapping("/reviews/{reviewId}/actions") public ApiResponse<java.util.List<DesignReviewAction>> reviewActions(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID reviewId){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.reviewActions(contexts.forProject(auth,p),p,reviewId));}
 @GetMapping("/{id}/versions") public ApiResponse<DesignArtifactHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="100") int limit){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.history(contexts.forProject(auth,p),p,id,before,limit));}
 @GetMapping("/{id}/versions/{version}") public ApiResponse<DesignArtifactVersion> version(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@PathVariable long version){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.get(contexts.forProject(auth,p),p,id,version));}
}
