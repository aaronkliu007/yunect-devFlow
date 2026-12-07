package com.yunect.devflow.app;

import com.yunect.devflow.project.api.ProjectRef;
import com.yunect.devflow.project.api.ProjectAccessPort;
import com.yunect.devflow.project.api.ProjectAction;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.requirement.api.RequirementManagementPort;
import com.yunect.devflow.requirement.api.RequirementVersion;
import com.yunect.devflow.security.api.TenantId;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/open/v1/tenants/{tenant}/projects/{project}/requirements")
@ConditionalOnExpression("'${devflow.local-auth.enabled:false}' == 'true' && '${devflow.requirement.api.enabled:false}' == 'true'")
public final class OpenRequirementController {
    private final ProjectContextFactory contexts;
    private final RequirementReadPort requirements;
    private final ProjectAccessPort access;
    private final java.util.Optional<RequirementManagementPort> management;
    public OpenRequirementController(ProjectContextFactory contexts,RequirementReadPort requirements,java.util.Optional<RequirementManagementPort> management,ProjectAccessPort access){this.contexts=contexts;this.requirements=requirements;this.management=management;this.access=access;}
    public record CreateInput(UUID id,String title,String description) { }
    @PostMapping public ApiResponse<RequirementVersion> create(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,@PathVariable("project") String project,@RequestBody CreateInput input) {
        if(input==null || input.id()==null || input.title()==null || input.description()==null)throw new IllegalArgumentException("id, title and description required");
        var reference=new ProjectRef(new TenantId(tenant),project);
        var context=contexts.forProject(actor,reference);
        var service=management.orElseThrow(()->new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
        return ApiResponse.success(service.create(context,input.id(),reference,input.title(),input.description()));
    }
    public record SearchHit(UUID id,String code,String title,long version) { }
    public record SearchResult(java.util.List<SearchHit> items,String nextCursor) { public SearchResult { items=java.util.List.copyOf(items); } }
    @GetMapping("/search") public ApiResponse<SearchResult> search(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,
            @PathVariable("project") String project,@RequestParam("q") String query,@RequestParam(value="after",required=false) String after) {
        if(query==null || query.isBlank() || query.length()>120) throw new IllegalArgumentException("invalid query");
        var reference=new ProjectRef(new TenantId(tenant),project);var context=contexts.forProject(actor,reference);
        var page=requirements.searchPage(context,reference,after,25,query);
        var numbers=requirements.publicNumbers(context,reference,page.items().stream().map(RequirementVersion::id).toList());
        var hits=page.items().stream().map(item->{var number=numbers.get(item.id());
            if(number==null || number<1)throw new IllegalStateException("requirement number unavailable");
            return new SearchHit(item.id(),"REQ-"+String.format(java.util.Locale.ROOT,"%05d",number),item.title(),item.version());}).toList();
        return ApiResponse.success(new SearchResult(hits,page.nextCursor()));
    }
    @GetMapping("/{id}") public ApiResponse<RequirementVersion> get(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,@PathVariable("project") String project,@PathVariable("id") UUID id) {
        var reference=new ProjectRef(new TenantId(tenant),project);
        return ApiResponse.success(requirements.getCurrent(contexts.forProject(actor,reference),reference,id));
    }
    @PostMapping("/{id}/discussion-link-access") public org.springframework.http.ResponseEntity<Void> authorizeDiscussionLink(JwtAuthenticationToken actor,@PathVariable("tenant") String tenant,@PathVariable("project") String project,@PathVariable("id") UUID id) {
        var reference=new ProjectRef(new TenantId(tenant),project);var context=contexts.forProject(actor,reference);
        access.requireAccess(context,reference,ProjectAction.VIEW);
        access.requireAccess(context,reference,ProjectAction.EDIT_REQUIREMENT);
        requirements.getCurrent(context,reference,id);
        access.requireAccess(context,reference,ProjectAction.EDIT_REQUIREMENT);
        return org.springframework.http.ResponseEntity.noContent().cacheControl(org.springframework.http.CacheControl.noStore()).build();
    }
}
