package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementExcelImportPort;
import com.yunect.devflow.security.api.TenantId;
import java.io.IOException;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirement-imports")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' || '${devflow.api.enabled:false}' == 'true'")
public final class RequirementExcelImportController {
 private final ProjectContextFactory contexts;private final RequirementExcelImportPort imports;
 public RequirementExcelImportController(ProjectContextFactory contexts,RequirementExcelImportPort imports){this.contexts=contexts;this.imports=imports;}
 private static ProjectRef project(String tenant,String project){return new ProjectRef(new TenantId(tenant),project);}
 @GetMapping("/template") public ResponseEntity<byte[]> template(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var p=project(tenantId,projectId);return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=devflow-requirements.xlsx").header(HttpHeaders.CACHE_CONTROL,"no-store").body(imports.template(contexts.forProject(auth,p),p));}
 @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) public ApiResponse<RequirementExcelImportPort.Preview> preview(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestPart("file") MultipartFile file) throws IOException {var p=project(tenantId,projectId);if(file.getOriginalFilename()==null || file.getSize()>2*1024*1024)throw new IllegalArgumentException("文件无效或超过2MB");var actor=contexts.forProject(auth,p);try(var input=file.getInputStream()){var id=imports.createPreview(actor,p,file.getOriginalFilename(),input);return ApiResponse.success(imports.getPreview(actor,p,id));}}
 @GetMapping("/{batch}") public ApiResponse<RequirementExcelImportPort.Preview> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID batch){var p=project(tenantId,projectId);return ApiResponse.success(imports.getPreview(contexts.forProject(auth,p),p,batch));}
 public record ConfirmInput(UUID requestId) {}
 @GetMapping("/updates/template") public ResponseEntity<byte[]> updateTemplate(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(defaultValue="0") long after){var p=project(tenantId,projectId);var result=imports.updateTemplate(contexts.forProject(auth,p),p,after);var response=ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=devflow-requirements-update.xlsx").header(HttpHeaders.CACHE_CONTROL,"no-store");if(result.nextAfter()!=null)response.header("X-Next-After",result.nextAfter().toString());return response.body(result.content());}
 @PostMapping(value="/updates",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) public ApiResponse<RequirementExcelImportPort.UpdatePreview> updatePreview(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestPart("file") MultipartFile file)throws IOException{var p=project(tenantId,projectId);if(file.getOriginalFilename()==null||file.getSize()>2*1024*1024)throw new IllegalArgumentException("文件无效或超过2MB");var actor=contexts.forProject(auth,p);try(var input=file.getInputStream()){var id=imports.createUpdatePreview(actor,p,file.getOriginalFilename(),input);return ApiResponse.success(imports.getUpdatePreview(actor,p,id));}}
 @GetMapping("/updates/{batch}") public ApiResponse<RequirementExcelImportPort.UpdatePreview> getUpdate(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID batch){var p=project(tenantId,projectId);return ApiResponse.success(imports.getUpdatePreview(contexts.forProject(auth,p),p,batch));}
 @PostMapping("/updates/{batch}/cancel") public ApiResponse<Boolean> cancelUpdate(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID batch){var p=project(tenantId,projectId);imports.cancelUpdatePreview(contexts.forProject(auth,p),p,batch);return ApiResponse.success(true);}
 @PostMapping("/updates/{batch}/confirm") public ApiResponse<RequirementExcelImportPort.UpdatePreview> confirmUpdate(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID batch,@RequestBody ConfirmInput input){var p=project(tenantId,projectId);return ApiResponse.success(imports.confirmUpdate(contexts.forProject(auth,p),p,batch,input.requestId()));}
 @PostMapping("/{batch}/cancel") public ApiResponse<Boolean> cancel(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID batch){var p=project(tenantId,projectId);imports.cancelPreview(contexts.forProject(auth,p),p,batch);return ApiResponse.success(true);}
 @PostMapping("/{batch}/confirm") public ApiResponse<RequirementExcelImportPort.Preview> confirm(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID batch,@RequestBody ConfirmInput input){var p=project(tenantId,projectId);return ApiResponse.success(imports.confirm(contexts.forProject(auth,p),p,batch,input.requestId()));}
}
