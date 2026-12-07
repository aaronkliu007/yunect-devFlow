package com.yunect.devflow.app;

import com.yunect.devflow.attachment.internal.RequirementAttachmentService;
import com.yunect.devflow.attachment.internal.RequirementAttachmentOperations;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.yunect.foundation.file.FileUpload;
import org.yunect.foundation.web.ApiResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirement-attachments")
@ConditionalOnExpression("'${devflow.modules.attachments.enabled:false}' == 'true' && '${devflow.requirement.api.enabled:false}' == 'true'")
public final class RequirementAttachmentController {
 private final ProjectContextFactory contexts;private final RequirementAttachmentOperations files;
 public RequirementAttachmentController(ProjectContextFactory contexts,RequirementAttachmentOperations files){this.contexts=contexts;this.files=files;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record DeleteInput(UUID requestId){}
 @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 public ApiResponse<UUID> upload(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam UUID id,@RequestParam UUID requirementId,@RequestParam long requirementVersion,@RequestPart("file") MultipartFile file){var p=project(tenantId,projectId);var name=file.getOriginalFilename();var type=file.getContentType();if(name==null || type==null)throw new IllegalArgumentException("file metadata required");return ApiResponse.success(files.upload(contexts.forProject(auth,p),p,id,requirementId,requirementVersion,new FileUpload(name,type,file.getSize(),file::getInputStream)));}
 @GetMapping public ApiResponse<RequirementAttachmentService.AttachmentPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam UUID requirementId,@RequestParam long requirementVersion,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(files.list(contexts.forProject(auth,p),p,requirementId,requirementVersion,after,limit));}
 @GetMapping("/pending") public ApiResponse<RequirementAttachmentService.PendingPage> pending(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam UUID requirementId,@RequestParam long requirementVersion){var p=project(tenantId,projectId);return ApiResponse.success(files.pending(contexts.forProject(auth,p),p,requirementId,requirementVersion));}
 @GetMapping("/{id}/download") public ResponseEntity<InputStreamResource> download(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);var result=files.open(contexts.forProject(auth,p),p,id);return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).contentLength(result.length()).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(result.filename(),StandardCharsets.UTF_8).build().toString()).header(HttpHeaders.CACHE_CONTROL,"no-store").header("X-Content-Type-Options","nosniff").body(new InputStreamResource(result.content()));}
 @PostMapping("/{id}/delete") public ApiResponse<Boolean> delete(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody DeleteInput input){var p=project(tenantId,projectId);files.delete(contexts.forProject(auth,p),p,id,input.requestId());return ApiResponse.success(true);}
 @PostMapping("/{id}/cancel-upload") public ApiResponse<Boolean> cancelUpload(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);files.cancelPending(contexts.forProject(auth,p),p,id);return ApiResponse.success(true);}
}
