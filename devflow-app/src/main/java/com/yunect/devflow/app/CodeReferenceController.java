package com.yunect.devflow.app;
import com.yunect.devflow.code.api.CodeReferencePort.*;
import com.yunect.devflow.code.internal.CodeReferenceService;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/{itemId}/code-references")
@ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class CodeReferenceController {
 private final ProjectContextFactory contexts;private final CodeReferenceService service;
 private com.yunect.devflow.code.internal.GitLabPipelineEvents pipelines;
 @org.springframework.beans.factory.annotation.Autowired(required=false) void setPipelines(com.yunect.devflow.code.internal.GitLabPipelineEvents pipelines){this.pipelines=pipelines;}
 public CodeReferenceController(ProjectContextFactory contexts,CodeReferenceService service){this.contexts=contexts;this.service=service;}
 public record CreateInput(UUID id,String repository,String revision,String commitUrl) {}
 public record RevokeInput(UUID requestId,String reason) {}
 @GetMapping("/{id}/pipelines") public ApiResponse<com.yunect.devflow.code.internal.GitLabPipelineEvents.Page> pipelines(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId,@PathVariable UUID id){if(pipelines==null)throw new IllegalArgumentException("pipeline events unavailable");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(pipelines.forReference(contexts.forProject(auth,project),project,itemId,id,service));}
 @GetMapping public ApiResponse<Page> page(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(service.page(contexts.forProject(auth,project),project,itemId,after,limit));}
 @PostMapping public ApiResponse<Reference> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId,@RequestBody CreateInput input){if(input==null)throw new IllegalArgumentException("input required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(service.create(contexts.forProject(auth,project),project,itemId,input.id(),input.repository(),input.revision(),input.commitUrl()));}
 @PostMapping("/{id}/revoke") public ApiResponse<Reference> revoke(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId,@PathVariable UUID id,@RequestBody RevokeInput input){if(input==null)throw new IllegalArgumentException("input required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(service.revoke(contexts.forProject(auth,project),project,itemId,id,input.requestId(),input.reason()));}
}
