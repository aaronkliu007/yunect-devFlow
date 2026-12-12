package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}")
@ConditionalOnExpression("'${devflow.authorization.mode:memory}' == 'database' && ${devflow.work-item.api.enabled:false} && ${devflow.modules.work-item.enabled:true}")
public final class WorkItemCustomFieldsController {
 private final ProjectContextFactory contexts;private final WorkItemCustomFieldsPort fields;
 public WorkItemCustomFieldsController(ProjectContextFactory contexts,WorkItemCustomFieldsPort fields){this.contexts=contexts;this.fields=fields;}
 public record Create(UUID id,String name,WorkItemCustomFieldsPort.Kind type,List<String> options){}
 public record Configure(Long expectedRevision,String name,Boolean enabled,List<String> options){}
 public record SetValue(Long expectedRevision,Long fieldRevision,UUID requestId,String value){}
 private ProjectRef project(String tenant,String project){return new ProjectRef(new TenantId(tenant),project);}
 @GetMapping("/work-item-custom-fields") public ApiResponse<List<WorkItemCustomFieldsPort.Field>> fields(JwtAuthenticationToken a,@PathVariable String tenantId,@PathVariable String projectId){var p=project(tenantId,projectId);return ApiResponse.success(fields.fields(contexts.forProject(a,p),p));}
 @PostMapping("/work-item-custom-fields") public ApiResponse<WorkItemCustomFieldsPort.Field> create(JwtAuthenticationToken a,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Create input){if(input.id()==null||input.type()==null)throw new IllegalArgumentException("field required");var p=project(tenantId,projectId);return ApiResponse.success(fields.create(contexts.forProject(a,p),p,input.id(),input.name(),input.type(),input.options()));}
 @PutMapping("/work-item-custom-fields/{fieldId}") public ApiResponse<WorkItemCustomFieldsPort.Field> configure(JwtAuthenticationToken a,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID fieldId,@RequestBody Configure input){if(input.expectedRevision()==null||input.enabled()==null)throw new IllegalArgumentException("field required");var p=project(tenantId,projectId);return ApiResponse.success(fields.configure(contexts.forProject(a,p),p,fieldId,input.expectedRevision(),input.name(),input.enabled(),input.options()));}
 @GetMapping("/work-item-custom-fields/{fieldId}/history") public ApiResponse<WorkItemCustomFieldsPort.FieldHistoryPage> fieldHistory(JwtAuthenticationToken a,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID fieldId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(fields.fieldHistory(contexts.forProject(a,p),p,fieldId,before,limit));}
 @GetMapping("/work-items/{itemId}/custom-fields") public ApiResponse<List<WorkItemCustomFieldsPort.Value>> values(JwtAuthenticationToken a,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId){var p=project(tenantId,projectId);return ApiResponse.success(fields.values(contexts.forProject(a,p),p,new WorkItemId(itemId)));}
 @GetMapping("/work-items/{itemId}/custom-fields/{fieldId}/history") public ApiResponse<WorkItemCustomFieldsPort.HistoryPage> history(JwtAuthenticationToken a,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId,@PathVariable UUID fieldId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(fields.history(contexts.forProject(a,p),p,new WorkItemId(itemId),fieldId,before,limit));}
 @PutMapping("/work-items/{itemId}/custom-fields/{fieldId}") public ApiResponse<WorkItemCustomFieldsPort.Value> value(JwtAuthenticationToken a,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID itemId,@PathVariable UUID fieldId,@RequestBody SetValue input){if(input.expectedRevision()==null||input.fieldRevision()==null||input.requestId()==null)throw new IllegalArgumentException("value revision required");var p=project(tenantId,projectId);return ApiResponse.success(fields.setValue(contexts.forProject(a,p),p,new WorkItemId(itemId),fieldId,input.expectedRevision(),input.fieldRevision(),input.requestId(),input.value()));}
}
