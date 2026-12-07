package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.workitem.api.*;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

/** API-key requests still execute DevFlow's current tenant and project permission checks. */
@RestController
@RequestMapping("/api/open/v1/tenants/{tenant}/projects/{project}/work-items")
@ConditionalOnExpression("'${devflow.local-auth.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class OpenWorkItemController {
    private final ProjectContextFactory contexts;
    private final WorkItemQueryService workItems;
    private final IdempotentWorkItemCommandService commands;
    public OpenWorkItemController(ProjectContextFactory contexts,WorkItemQueryService workItems,IdempotentWorkItemCommandService commands){this.contexts=contexts;this.workItems=workItems;this.commands=commands;}
    public record CreateInput(UUID id,String title,WorkItemType type) { }
    @PostMapping public ApiResponse<WorkItemView> create(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,@PathVariable("project") String project,@RequestBody CreateInput input) {
        if(input==null || input.id()==null || input.title()==null || input.type()==null) throw new IllegalArgumentException("id, title and type required");
        var reference=new ProjectRef(new TenantId(tenant),project);
        return ApiResponse.success(commands.create(contexts.forProject(actor,reference),new WorkItemId(input.id()),new CreateWorkItemCommand(reference,input.title(),input.type())));
    }
    public record SearchHit(UUID id,String code,String title,String type) { }
    public record SearchResult(java.util.List<SearchHit> items,UUID nextCursor) { public SearchResult { items=java.util.List.copyOf(items); } }
    @GetMapping("/search") public ApiResponse<SearchResult> search(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,
            @PathVariable("project") String project,@RequestParam("q") String query,@RequestParam(value="before",required=false) UUID before) {
        if(query==null || query.isBlank() || query.length()>120) throw new IllegalArgumentException("invalid query");
        var reference=new ProjectRef(new TenantId(tenant),project);var context=contexts.forProject(actor,reference);
        var page=workItems.searchWorkItems(context,reference,new WorkItemFilter(null,null,null,null,query),before,25);
        var numbers=workItems.publicNumbers(context,reference,page.items().stream().map(item->item.id().value()).toList());
        var hits=page.items().stream().map(item->{var id=item.id().value();var number=numbers.get(id);
            if(number==null || number<1) throw new IllegalStateException("work item number unavailable");
            return new SearchHit(id,(item.type()==WorkItemType.DEFECT?"BUG-":"TASK-")+String.format(java.util.Locale.ROOT,"%05d",number),item.title(),item.type().name());}).toList();
        return ApiResponse.success(new SearchResult(hits,page.nextCursor()));
    }
    @GetMapping("/{id}") public ApiResponse<WorkItemView> get(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,@PathVariable("project") String project,@PathVariable("id") UUID id) {
        var reference=new ProjectRef(new TenantId(tenant),project);
        return ApiResponse.success(workItems.get(contexts.forProject(actor,reference),reference,new WorkItemId(id)));
    }
}
