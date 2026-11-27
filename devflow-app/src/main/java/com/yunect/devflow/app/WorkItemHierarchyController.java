package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.SubjectRef;
import java.time.LocalDate;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemHierarchyService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items/{id}")
@ConditionalOnProperty(prefix="devflow.work-item.api",name="enabled",havingValue="true")
public final class WorkItemHierarchyController {
 private final ProjectContextFactory contexts;private final WorkItemHierarchyService tree;
 public WorkItemHierarchyController(ProjectContextFactory contexts,WorkItemHierarchyService tree){this.contexts=contexts;this.tree=tree;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record ParentInput(UUID requestId,long expectedItemRevision,long expectedLinkRevision,UUID parentId){}
 public record PlanningInput(String assigneeIssuer,String assigneeSubject,LocalDate startDate,LocalDate dueDate,WorkItemPriority priority){}
 public record ChildInput(UUID requestId,UUID childId,long expectedParentRevision,String title,WorkItemType type,PlanningInput planning){}
 @GetMapping("/parent") public ApiResponse<WorkItemParent> parent(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(tree.get(contexts.forProject(auth,p),p,new WorkItemId(id)));}
 @GetMapping("/parent/detail") public ApiResponse<WorkItemView> parentDetail(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(tree.parentDetail(contexts.forProject(auth,p),p,new WorkItemId(id)));}
 @PutMapping("/parent") public ApiResponse<WorkItemParent> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody ParentInput input){var p=project(tenantId,projectId);return ApiResponse.success(tree.change(contexts.forProject(auth,p),p,new WorkItemId(id),input.expectedItemRevision(),input.expectedLinkRevision(),input.requestId(),input.parentId()==null?null:new WorkItemId(input.parentId())));}
 @GetMapping("/parent/history") public ApiResponse<WorkItemHierarchyHistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(tree.history(contexts.forProject(auth,p),p,new WorkItemId(id),before,limit));}
 @GetMapping("/children") public ApiResponse<WorkItemPage> children(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(tree.children(contexts.forProject(auth,p),p,new WorkItemId(id),after,limit));}
 @GetMapping("/children/requests/{requestId}") public ApiResponse<WorkItemHierarchyService.ChildCreationReceipt> childReceipt(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@PathVariable UUID requestId){var p=project(tenantId,projectId);return ApiResponse.success(tree.childCreationReceipt(contexts.forProject(auth,p),p,new WorkItemId(id),requestId));}
 @PostMapping("/children") public ApiResponse<WorkItemView> createChild(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody ChildInput input){if(input.title()==null || input.type()==null || input.childId()==null)throw new IllegalArgumentException("title, type and child id required");var p=project(tenantId,projectId);var planning=input.planning();if(planning==null)return ApiResponse.success(tree.createChild(contexts.forProject(auth,p),p,new WorkItemId(id),input.expectedParentRevision(),new WorkItemId(input.childId()),input.requestId(),input.title(),input.type()));if((planning.assigneeIssuer()==null)!=(planning.assigneeSubject()==null) || (planning.assigneeIssuer()!=null && (planning.assigneeIssuer().isBlank() || planning.assigneeSubject().isBlank())))throw new IllegalArgumentException("invalid assignee");var assignee=planning.assigneeIssuer()==null?null:new SubjectRef(planning.assigneeIssuer(),planning.assigneeSubject(),true);return ApiResponse.success(tree.createChild(contexts.forProject(auth,p),p,new WorkItemId(id),input.expectedParentRevision(),new WorkItemId(input.childId()),input.requestId(),input.title(),input.type(),assignee,planning.startDate(),planning.dueDate(),planning.priority()==null?WorkItemPriority.NORMAL:planning.priority()));}
}
