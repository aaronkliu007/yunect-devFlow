package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.time.internal.JdbcTimeApproval;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/time-approval-queue")
@ConditionalOnProperty(prefix="devflow.modules.time",name="enabled",havingValue="true")
public final class TimeApprovalQueueController {
 private final ProjectContextFactory contexts;private final JdbcTimeApproval approvals;
 public TimeApprovalQueueController(ProjectContextFactory contexts,JdbcTimeApproval approvals){this.contexts=contexts;this.approvals=approvals;}
 @GetMapping public ApiResponse<JdbcTimeApproval.PendingPage> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) String after,@RequestParam(defaultValue="50") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);return ApiResponse.success(approvals.pending(contexts.forProject(auth,project),project,after,limit));}
}
