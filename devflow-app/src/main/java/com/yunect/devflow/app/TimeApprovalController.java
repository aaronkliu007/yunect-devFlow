package com.yunect.devflow.app;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.time.internal.JdbcTimeApproval;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/time-entries/{id}/approval")
@ConditionalOnProperty(prefix="devflow.modules.time",name="enabled",havingValue="true")
public final class TimeApprovalController {
 private final ProjectContextFactory contexts;private final JdbcTimeApproval approvals;
 public TimeApprovalController(ProjectContextFactory contexts,JdbcTimeApproval approvals){this.contexts=contexts;this.approvals=approvals;}
 public record Input(String ownerIssuer,String ownerSubject,Long entryVersion,Long expectedRevision,UUID requestId,String action,String reason){}
 private ProjectRef project(String tenant,String id){return new ProjectRef(new TenantId(tenant),id);}
 private String[] owner(TrustedRequestContext context,String issuer,String subject){if((issuer==null)!=(subject==null))throw new IllegalArgumentException("owner fields required together");return issuer==null?new String[]{context.subject().issuer(),context.subject().subject()}:new String[]{issuer,subject};}
 @GetMapping public ApiResponse<JdbcTimeApproval.State> get(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) String ownerIssuer,@RequestParam(required=false) String ownerSubject){var p=project(tenantId,projectId);var ctx=contexts.forProject(auth,p);var o=owner(ctx,ownerIssuer,ownerSubject);return ApiResponse.success(approvals.get(ctx,p,id,o[0],o[1]));}
 @PostMapping public ApiResponse<JdbcTimeApproval.State> change(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestBody Input input){if(input.entryVersion()==null||input.expectedRevision()==null||input.requestId()==null||input.action()==null)throw new IllegalArgumentException("approval fields required");var p=project(tenantId,projectId);var ctx=contexts.forProject(auth,p);var o=owner(ctx,input.ownerIssuer(),input.ownerSubject());return ApiResponse.success(approvals.transition(ctx,p,id,o[0],o[1],input.entryVersion(),input.expectedRevision(),input.requestId(),input.action(),input.reason()==null?"":input.reason()));}
 @GetMapping("/history") public ApiResponse<List<JdbcTimeApproval.Event>> history(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id,@RequestParam(required=false) String ownerIssuer,@RequestParam(required=false) String ownerSubject,@RequestParam(defaultValue="50") int limit,@RequestParam(required=false) Long before){var p=project(tenantId,projectId);var ctx=contexts.forProject(auth,p);var o=owner(ctx,ownerIssuer,ownerSubject);return ApiResponse.success(approvals.history(ctx,p,id,o[0],o[1],limit,before));}
}
