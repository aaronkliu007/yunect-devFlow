package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.test.internal.TestExecutionDefectLinks;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenant}/projects/{project}/test-cases/{caseId}/executions/{executionId}/defects")
@ConditionalOnExpression("'${devflow.modules.test-management.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class TestExecutionDefectLinkController {
 private final ProjectContextFactory contexts;private final TestExecutionDefectLinks links;
 public TestExecutionDefectLinkController(ProjectContextFactory contexts,TestExecutionDefectLinks links){this.contexts=contexts;this.links=links;}
 public record Input(UUID requestId,UUID defectId){}
 public record UnlinkInput(UUID requestId,String reason){}
 @GetMapping public ApiResponse<TestExecutionDefectLinks.Page> list(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID caseId,@PathVariable UUID executionId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=new ProjectRef(new TenantId(tenant),project);return ApiResponse.success(links.page(contexts.forProject(auth,p),p,caseId,executionId,after,limit));}
 @PostMapping public ApiResponse<TestExecutionDefectLinks.Link> link(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID caseId,@PathVariable UUID executionId,@RequestBody Input input){if(input.requestId()==null || input.defectId()==null)throw new IllegalArgumentException("request and defect required");var p=new ProjectRef(new TenantId(tenant),project);return ApiResponse.success(links.link(contexts.forProject(auth,p),p,caseId,executionId,input.requestId(),input.defectId()));}
 @PostMapping("/{linkId}/unlink") public ApiResponse<TestExecutionDefectLinks.Revocation> unlink(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID caseId,@PathVariable UUID executionId,@PathVariable UUID linkId,@RequestBody UnlinkInput input){var p=new ProjectRef(new TenantId(tenant),project);return ApiResponse.success(links.unlink(contexts.forProject(auth,p),p,caseId,executionId,linkId,input.requestId(),input.reason()));}
 @GetMapping("/history") public ApiResponse<TestExecutionDefectLinks.HistoryPage> history(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID caseId,@PathVariable UUID executionId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=new ProjectRef(new TenantId(tenant),project);return ApiResponse.success(links.history(contexts.forProject(auth,p),p,caseId,executionId,after,limit));}
}
