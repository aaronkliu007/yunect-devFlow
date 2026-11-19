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
@RequestMapping("/api/v1/tenants/{tenant}/projects/{project}/work-items/{defectId}/test-executions")
@ConditionalOnExpression("'${devflow.modules.test-management.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class DefectTestExecutionsController {
 private final ProjectContextFactory contexts;private final TestExecutionDefectLinks links;
 public DefectTestExecutionsController(ProjectContextFactory contexts,TestExecutionDefectLinks links){this.contexts=contexts;this.links=links;}
 @GetMapping public ApiResponse<TestExecutionDefectLinks.ReferencePage> list(JwtAuthenticationToken auth,@PathVariable String tenant,@PathVariable String project,@PathVariable UUID defectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var p=new ProjectRef(new TenantId(tenant),project);return ApiResponse.success(links.byDefect(contexts.forProject(auth,p),p,defectId,after,limit));}
}
