package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.SubjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.*;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/work-items")
@ConditionalOnProperty(prefix="devflow.work-item.api",name="enabled",havingValue="true")
public final class StandaloneWorkItemCreationController {
    private final ProjectContextFactory contexts;
    private final ObjectProvider<StandaloneInitialWorkItemCreationService> creation;
    public StandaloneWorkItemCreationController(ProjectContextFactory contexts,ObjectProvider<StandaloneInitialWorkItemCreationService> creation) { this.contexts=contexts;this.creation=creation; }
    public record Input(UUID id,String title,WorkItemType type,String assigneeIssuer,String assigneeSubject,LocalDate startDate,LocalDate dueDate,WorkItemPriority priority,WorkItemDetailsService.Severity severity) {}
    @PostMapping("/with-initial-plan") public ApiResponse<WorkItemView> create(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody Input input) {
        if(input.id()==null || input.title()==null || ((input.assigneeIssuer()==null)!=(input.assigneeSubject()==null))) throw new IllegalArgumentException("invalid initial work item");
        var service=creation.getIfAvailable();if(service==null)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"initial planning unavailable");
        var project=new ProjectRef(new TenantId(tenantId),projectId);
        var assignee=input.assigneeIssuer()==null?null:new SubjectRef(input.assigneeIssuer(),input.assigneeSubject(),true);
        var plan=new StandaloneInitialWorkItemPlan(new CreateWorkItemCommand(project,input.title(),input.type()==null?WorkItemType.TASK:input.type()),assignee,input.startDate(),input.dueDate(),input.priority()==null?WorkItemPriority.NORMAL:input.priority(),input.severity());
        return ApiResponse.success(service.createStandaloneWithInitialPlan(contexts.forProject(auth,project),new WorkItemId(input.id()),plan));
    }
}
