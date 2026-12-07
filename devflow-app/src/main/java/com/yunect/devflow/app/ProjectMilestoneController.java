package com.yunect.devflow.app;
import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.TenantId;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/milestones")
@ConditionalOnProperty(prefix="devflow.project.api",name="enabled",havingValue="true")
public final class ProjectMilestoneController {
 private final ProjectContextFactory contexts;private final ProjectMilestoneService milestones;
 private MilestoneVersionPort versionLinks;
 public ProjectMilestoneController(ProjectContextFactory contexts,ProjectMilestoneService milestones){this.contexts=contexts;this.milestones=milestones;}
 @org.springframework.beans.factory.annotation.Autowired(required=false) void versionLinks(MilestoneVersionPort links){this.versionLinks=links;}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 public record CreateInput(UUID id,String name,LocalDate plannedDate){}
 public record UpdateInput(UUID requestId,long expectedRevision,String name,LocalDate plannedDate,String status){}
 @GetMapping public ApiResponse<List<ProjectMilestone>> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var p=project(tenantId,projectId);return ApiResponse.success(milestones.list(contexts.forProject(auth,p),p));}
 @GetMapping("/page") public ApiResponse<ProjectMilestoneService.Page> page(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) LocalDate afterDate,@RequestParam(required=false) UUID afterId,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="all") String filter,@RequestParam(required=false) LocalDate asOf,@RequestParam(defaultValue="") String keyword){var p=project(tenantId,projectId);return ApiResponse.success(milestones.page(contexts.forProject(auth,p),p,afterDate,afterId,limit,filter,asOf,keyword));}
 @GetMapping("/{id}") public ApiResponse<ProjectMilestone> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(milestones.get(contexts.forProject(auth,p),p,id));}
 @PostMapping public ApiResponse<ProjectMilestone> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody CreateInput input){var p=project(tenantId,projectId);return ApiResponse.success(milestones.create(contexts.forProject(auth,p),p,input.id(),input.name(),input.plannedDate()));}
 @PutMapping("/{id}") public ApiResponse<ProjectMilestone> update(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody UpdateInput input){var p=project(tenantId,projectId);return ApiResponse.success(milestones.update(contexts.forProject(auth,p),p,id,input.requestId(),input.expectedRevision(),input.name(),input.plannedDate(),input.status()));}
 @GetMapping("/{id}/history") public ApiResponse<ProjectMilestoneHistory> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) Long before,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(milestones.history(contexts.forProject(auth,p),p,id,before,limit));}
 public record VersionInput(UUID requestId,long expectedRevision,UUID versionId){}
 public record SummaryInput(List<UUID> ids){}
 @PostMapping("/version-summaries") public ApiResponse<List<MilestoneVersionPort.Summary>> summaries(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody SummaryInput input){if(input==null)throw new IllegalArgumentException("ids required");var p=project(tenantId,projectId);return ApiResponse.success(requireLinks().summaries(contexts.forProject(auth,p),p,input.ids()));}
 @GetMapping("/{id}/version") public ApiResponse<MilestoneVersionPort.Link> version(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(requireLinks().get(contexts.forProject(auth,p),p,id));}
 @PutMapping("/{id}/version") public ApiResponse<MilestoneVersionPort.Link> changeVersion(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody VersionInput input){var p=project(tenantId,projectId);return ApiResponse.success(requireLinks().change(contexts.forProject(auth,p),p,id,input.expectedRevision(),input.requestId(),input.versionId()));}
 @GetMapping("/{id}/version/history") public ApiResponse<List<MilestoneVersionPort.Event>> versionHistory(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id){var p=project(tenantId,projectId);return ApiResponse.success(requireLinks().history(contexts.forProject(auth,p),p,id));}
 private MilestoneVersionPort requireLinks(){if(versionLinks==null)throw new IllegalArgumentException("milestone version links unavailable");return versionLinks;}
 @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class) public org.springframework.http.ResponseEntity<Void> duplicate(){return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT).build();}
}
