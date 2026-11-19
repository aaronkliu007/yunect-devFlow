package com.yunect.devflow.app;
import com.yunect.devflow.design.api.*;
import com.yunect.devflow.design.internal.DesignArtifactService;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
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
 @PostMapping public ApiResponse<DesignArtifactVersion> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.create(contexts.forProject(auth,p),p,input.id(),input.requirementId(),input.requirementVersion(),input.title(),input.url(),input.notes()));}
 @PutMapping("/{id}") public ApiResponse<DesignArtifactVersion> revise(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody Revision input){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.revise(contexts.forProject(auth,p),p,id,input.expectedVersion(),input.requirementId(),input.requirementVersion(),input.title(),input.url(),input.notes()));}
 @GetMapping public ApiResponse<DesignArtifactPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam UUID requirementId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="100") int limit){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.forRequirement(contexts.forProject(auth,p),p,requirementId,after,limit));}
 @GetMapping("/{id}/versions") public ApiResponse<DesignArtifactHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="100") int limit){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.history(contexts.forProject(auth,p),p,id,before,limit));}
 @GetMapping("/{id}/versions/{version}") public ApiResponse<DesignArtifactVersion> version(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@PathVariable long version){var p=project(tenantId,projectId);return ApiResponse.success(artifacts.get(contexts.forProject(auth,p),p,id,version));}
}
