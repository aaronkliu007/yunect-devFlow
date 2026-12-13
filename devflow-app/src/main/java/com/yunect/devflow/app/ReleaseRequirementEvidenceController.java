package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectReleaseVersionReadPort;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.test.api.RequirementTestCasePort;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/versions/{versionId}/requirements/{requirementId}/test-evidence")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true' && '${devflow.modules.test-management.enabled:false}' == 'true'")
public final class ReleaseRequirementEvidenceController {
    private final ProjectContextFactory contexts;
    private final ProjectReleaseVersionReadPort versions;
    private final RequirementReadPort requirements;
    private final RequirementTestCasePort cases;
    public ReleaseRequirementEvidenceController(ProjectContextFactory contexts,ProjectReleaseVersionReadPort versions,RequirementReadPort requirements,RequirementTestCasePort cases){this.contexts=contexts;this.versions=versions;this.requirements=requirements;this.cases=cases;}
    @GetMapping public ApiResponse<RequirementTestCasePort.ReleaseEvidence> evidence(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@PathVariable UUID requirementId,@RequestParam long requirementVersion){
        var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(auth,project);
        versions.get(actor,project,versionId);requirements.getVersion(actor,project,requirementId,requirementVersion);
        var evidence=cases.releaseEvidence(actor,project,versionId,requirementId,requirementVersion);
        versions.get(actor,project,versionId);requirements.getVersion(actor,project,requirementId,requirementVersion);
        return ApiResponse.success(evidence);
    }
    @GetMapping("/assignments") public ApiResponse<RequirementTestCasePort.EvidencePage> assignments(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID versionId,@PathVariable UUID requirementId,@RequestParam long requirementVersion,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){
        var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(auth,project);
        versions.get(actor,project,versionId);requirements.getVersion(actor,project,requirementId,requirementVersion);
        var result=cases.releaseEvidenceAssignments(actor,project,versionId,requirementId,requirementVersion,after,limit);
        versions.get(actor,project,versionId);requirements.getVersion(actor,project,requirementId,requirementVersion);
        return ApiResponse.success(result);
    }
    @ExceptionHandler({com.yunect.devflow.project.api.ProjectAccessDeniedException.class,com.yunect.devflow.security.api.TenantAccessDeniedException.class,SecurityException.class})
    public org.springframework.http.ResponseEntity<Void> denied(){return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN).build();}
    @ExceptionHandler(IllegalArgumentException.class)
    public org.springframework.http.ResponseEntity<Void> invalid(){return org.springframework.http.ResponseEntity.badRequest().build();}
}
