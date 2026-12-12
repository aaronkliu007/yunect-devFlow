package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.time.api.TimeApprovalPort;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/time-entries/approval-states")
@ConditionalOnProperty(prefix="devflow.modules.time",name="enabled",havingValue="true")
public final class OwnTimeApprovalStatesController {
 private final ProjectContextFactory contexts;
 private final TimeApprovalPort approvals;
 public OwnTimeApprovalStatesController(ProjectContextFactory contexts,TimeApprovalPort approvals){this.contexts=contexts;this.approvals=approvals;}
 public record Input(List<UUID> ids){}
 @PostMapping public ApiResponse<Map<UUID,TimeApprovalPort.OwnState>> states(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input){
  var project=new ProjectRef(new TenantId(tenantId),projectId);
  return ApiResponse.success(approvals.ownStates(contexts.forProject(auth,project),project,input.ids()));
 }
}
