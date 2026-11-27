package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.test.api.RequirementTestCasePort;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/requirements/{requirementId}/test-cases")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.modules.test-management.enabled:false}' == 'true'")
public final class RequirementTestCasesController {
    private final ProjectContextFactory contexts;
    private final RequirementReadPort requirements;
    private final RequirementTestCasePort cases;
    public RequirementTestCasesController(ProjectContextFactory contexts,RequirementReadPort requirements,RequirementTestCasePort cases){this.contexts=contexts;this.requirements=requirements;this.cases=cases;}
    @GetMapping public ApiResponse<RequirementTestCasePort.Page> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){var project=new ProjectRef(new TenantId(tenantId),projectId);var context=contexts.forProject(auth,project);requirements.getCurrent(context,project,requirementId);return ApiResponse.success(cases.requirementCases(context,project,requirementId,after,limit));}
    @GetMapping("/summary") public ApiResponse<RequirementTestCasePort.Summary> summary(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID requirementId,@RequestParam long version){var project=new ProjectRef(new TenantId(tenantId),projectId);var context=contexts.forProject(auth,project);requirements.getVersion(context,project,requirementId,version);var value=cases.requirementCaseSummary(context,project,requirementId,version);requirements.getVersion(context,project,requirementId,version);return ApiResponse.success(value);}
}
