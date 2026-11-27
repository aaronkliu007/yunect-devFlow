package com.yunect.devflow.app;

import com.yunect.devflow.baseline.api.BaselineAdjustmentLookupPort;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.requirement.api.RequirementChangeReadPort;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TenantAccessDeniedException;
import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/baseline/ledger")
@ConditionalOnExpression("'${devflow.requirement.api.enabled:false}' == 'true' && '${devflow.modules.baseline.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class BaselineTraceController {
    private final ProjectContextFactory contexts;
    private final BaselineAdjustmentLookupPort baselines;
    private final RequirementChangeReadPort changes;
    private final RequirementReadPort requirements;
    public record RequirementLink(UUID id,long version,String title) {}
    public BaselineTraceController(ProjectContextFactory contexts,BaselineAdjustmentLookupPort baselines,RequirementChangeReadPort changes,RequirementReadPort requirements){this.contexts=contexts;this.baselines=baselines;this.changes=changes;this.requirements=requirements;}
    @GetMapping("/{changeId}/requirement") public ApiResponse<RequirementLink> requirement(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID changeId){
        var project=new ProjectRef(new TenantId(tenantId),projectId);var context=contexts.forProject(auth,project);
        if(!baselines.containsAdjustment(context,project,changeId))throw new IllegalArgumentException("adjustment unavailable");
        var change=changes.get(context,project,changeId);var requirement=requirements.getVersion(context,project,change.requirementId(),change.requirementVersion());
        return ApiResponse.success(new RequirementLink(requirement.id(),requirement.version(),requirement.title()));
    }
    @ExceptionHandler({ProjectAccessDeniedException.class,TenantAccessDeniedException.class,SecurityException.class}) public ResponseEntity<Void> denied(){return ResponseEntity.status(HttpStatus.FORBIDDEN).build();}
    @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Void> invalid(){return ResponseEntity.badRequest().build();}
}
