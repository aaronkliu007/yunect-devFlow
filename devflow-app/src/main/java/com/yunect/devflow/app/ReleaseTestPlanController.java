package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectReleaseVersionReadPort;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.test.api.TestManagementPort;
import com.yunect.devflow.test.api.TestPlan;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/versions/{versionId}/test-plans")
@ConditionalOnExpression("'${devflow.modules.test-management.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class ReleaseTestPlanController {
    private final ProjectContextFactory contexts;
    private final ProjectReleaseVersionReadPort versions;
    private final TestManagementPort tests;
    public ReleaseTestPlanController(ProjectContextFactory contexts,ProjectReleaseVersionReadPort versions,TestManagementPort tests) { this.contexts=contexts; this.versions=versions; this.tests=tests; }
    private ProjectRef project(String tenant,String id) { return new ProjectRef(new TenantId(tenant),id); }
    @GetMapping public ApiResponse<List<TestPlan>> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId) {
        var p=project(tenantId,projectId); var actor=contexts.forProject(auth,p); versions.get(actor,p,versionId); return ApiResponse.success(tests.releasePlans(actor,p,versionId));
    }
    @PutMapping("/{planId}") public ApiResponse<Boolean> link(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@PathVariable UUID planId) {
        var p=project(tenantId,projectId); var actor=contexts.forProject(auth,p); versions.get(actor,p,versionId); tests.linkReleasePlan(actor,p,versionId,planId); return ApiResponse.success(true);
    }
    @DeleteMapping("/{planId}") public ApiResponse<Boolean> unlink(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@PathVariable UUID planId) {
        var p=project(tenantId,projectId); var actor=contexts.forProject(auth,p); versions.get(actor,p,versionId); tests.unlinkReleasePlan(actor,p,versionId,planId); return ApiResponse.success(true);
    }
}
