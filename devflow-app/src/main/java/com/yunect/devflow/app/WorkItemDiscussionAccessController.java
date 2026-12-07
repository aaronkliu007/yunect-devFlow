package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectAccessDeniedException;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.WorkItemId;
import com.yunect.devflow.workitem.api.WorkItemQueryService;
import java.util.Objects;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Reports only current caller permissions; never delegates or exposes work item details. */
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items")
@ConditionalOnProperty(prefix="devflow.work-item.api",name="enabled",havingValue="true")
public final class WorkItemDiscussionAccessController {
    private final ProjectContextFactory contexts;
    private final WorkItemQueryService workItems;
    private final ProjectAccessPort permissions;
    public WorkItemDiscussionAccessController(ProjectContextFactory contexts,WorkItemQueryService workItems,ProjectAccessPort permissions) {
        this.contexts=Objects.requireNonNull(contexts);this.workItems=Objects.requireNonNull(workItems);this.permissions=Objects.requireNonNull(permissions);
    }
    public record Access(boolean canRead,boolean canLink) { }
    @GetMapping("/{id}/discussion-access")
    public ResponseEntity<Access> access(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable UUID id) {
        var project=new ProjectRef(new TenantId(tenantId),projectId);
        var actor=contexts.forProject(auth,project);
        permissions.requireAccess(actor,project,ProjectAction.VIEW);
        Objects.requireNonNull(workItems.get(actor,project,new WorkItemId(id)),"work item");
        boolean mayLink;
        try {permissions.requireAccess(actor,project,ProjectAction.UPDATE_WORK_ITEM);mayLink=true;}
        catch(ProjectAccessDeniedException denied) {mayLink=false;}
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Access(true,mayLink));
    }
}
