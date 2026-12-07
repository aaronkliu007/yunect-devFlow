package com.yunect.devflow.app;
import com.yunect.devflow.attachment.internal.TestExecutionEvidenceService;
import com.yunect.devflow.attachment.internal.TestExecutionEvidenceOperations;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.yunect.foundation.file.FileUpload;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenant}/projects/{project}/test-execution-evidence")
@ConditionalOnExpression("'${devflow.modules.attachments.enabled:false}' == 'true' && '${devflow.modules.test-management.enabled:false}' == 'true'")
public final class TestExecutionEvidenceController {
 private final ProjectContextFactory contexts;private final TestExecutionEvidenceOperations evidence;
 public TestExecutionEvidenceController(ProjectContextFactory contexts,TestExecutionEvidenceOperations evidence){this.contexts=contexts;this.evidence=evidence;}
 private ProjectRef project(String tenant,String project){return new ProjectRef(new TenantId(tenant),project);}
 public record DeleteInput(UUID requestId){}
 @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) public ApiResponse<UUID> upload(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@RequestParam UUID id,@RequestParam UUID caseId,@RequestParam UUID executionId,@RequestPart("file") MultipartFile file){var p=project(tenant,project);var name=file.getOriginalFilename();var type=file.getContentType();if(name==null || type==null)throw new IllegalArgumentException("file metadata required");return ApiResponse.success(evidence.upload(contexts.forProject(auth,p),p,id,caseId,executionId,new FileUpload(name,type,file.getSize(),file::getInputStream)));}
 @GetMapping public ApiResponse<TestExecutionEvidenceService.Page> list(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@RequestParam UUID caseId,@RequestParam UUID executionId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=project(tenant,project);return ApiResponse.success(evidence.list(contexts.forProject(auth,p),p,caseId,executionId,after,limit));}
 @GetMapping("/pending") public ApiResponse<TestExecutionEvidenceService.PendingPage> pending(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@RequestParam UUID caseId,@RequestParam UUID executionId){var p=project(tenant,project);return ApiResponse.success(evidence.pending(contexts.forProject(auth,p),p,caseId,executionId));}
 @GetMapping("/{id}/download") public ResponseEntity<InputStreamResource> download(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID id){var p=project(tenant,project);var result=evidence.open(contexts.forProject(auth,p),p,id);return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).contentLength(result.length()).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(result.filename(),StandardCharsets.UTF_8).build().toString()).header(HttpHeaders.CACHE_CONTROL,"no-store").header("X-Content-Type-Options","nosniff").body(new InputStreamResource(result.content()));}
 @PostMapping("/{id}/delete") public ApiResponse<Boolean> delete(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID id,@RequestBody DeleteInput input){var p=project(tenant,project);evidence.delete(contexts.forProject(auth,p),p,id,input.requestId());return ApiResponse.success(true);}
 @PostMapping("/{id}/cancel-upload") public ApiResponse<Boolean> cancel(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID id){var p=project(tenant,project);evidence.cancelPending(contexts.forProject(auth,p),p,id);return ApiResponse.success(true);}
}
