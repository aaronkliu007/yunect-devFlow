package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.time.internal.JdbcTimePeriodLock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/time-period-lock")
@ConditionalOnProperty(prefix="devflow.modules.time",name="enabled",havingValue="true")
public final class TimePeriodLockController {
 private final ProjectContextFactory contexts;private final JdbcTimePeriodLock locks;
 public TimePeriodLockController(ProjectContextFactory contexts,JdbcTimePeriodLock locks){this.contexts=contexts;this.locks=locks;}
 public record Input(Long expectedRevision,UUID requestId,LocalDate lockedThrough,Boolean unlock,String reason){}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 @GetMapping public ApiResponse<JdbcTimePeriodLock.State> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId){var p=project(tenantId,projectId);return ApiResponse.success(locks.getForEntry(contexts.forProject(auth,p),p));}
 @PutMapping public ApiResponse<Long> update(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){if(input.expectedRevision()==null||input.requestId()==null||(input.lockedThrough()==null&&!Boolean.TRUE.equals(input.unlock()))||(input.lockedThrough()!=null&&Boolean.TRUE.equals(input.unlock())))throw new IllegalArgumentException("revision, request and explicit lock action required");var p=project(tenantId,projectId);return ApiResponse.success(locks.update(contexts.forProject(auth,p),p,input.expectedRevision(),input.requestId(),input.lockedThrough(),input.reason()));}
 @GetMapping("/history") public ApiResponse<List<JdbcTimePeriodLock.Event>> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(defaultValue="50") int limit){var p=project(tenantId,projectId);return ApiResponse.success(locks.history(contexts.forProject(auth,p),p,limit));}
}
