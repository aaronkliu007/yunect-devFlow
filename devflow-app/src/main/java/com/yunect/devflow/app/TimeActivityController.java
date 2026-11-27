package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.time.api.TimeActivityDirectory;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/time-activities")
@ConditionalOnProperty(prefix="devflow.modules.time",name="enabled",havingValue="true")
public final class TimeActivityController {
    private final ProjectContextFactory contexts;private final TimeActivityDirectory activities;
    public TimeActivityController(ProjectContextFactory contexts,TimeActivityDirectory activities){this.contexts=contexts;this.activities=activities;}
    public record CreateInput(UUID id,String name) {}
    public record StateInput(long expectedVersion,Boolean active) {}
    public record PolicyInput(long expectedVersion,Boolean strict) {}
    @GetMapping public ApiResponse<List<TimeActivityDirectory.Activity>> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(activities.list(contexts.forProject(auth,project),project));}
    @PostMapping public ApiResponse<TimeActivityDirectory.Activity> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody CreateInput input){if(input.id()==null)throw new IllegalArgumentException("id required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(activities.create(contexts.forProject(auth,project),project,input.id(),input.name()));}
    @PutMapping("/{id}/state") public ApiResponse<TimeActivityDirectory.Activity> state(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody StateInput input){if(input.active()==null)throw new IllegalArgumentException("state required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(activities.setActive(contexts.forProject(auth,project),project,id,input.expectedVersion(),input.active()));}
    @GetMapping("/policy") public ApiResponse<TimeActivityDirectory.Policy> policy(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(activities.policy(contexts.forProject(auth,project),project));}
    @GetMapping("/history") public ApiResponse<TimeActivityDirectory.HistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) Long before,@RequestParam(defaultValue="30") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(activities.history(contexts.forProject(auth,project),project,before,limit));}
    @PutMapping("/policy") public ApiResponse<TimeActivityDirectory.Policy> policy(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody PolicyInput input){if(input.strict()==null)throw new IllegalArgumentException("policy required");var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(activities.setStrict(contexts.forProject(auth,project),project,input.expectedVersion(),input.strict()));}
}
