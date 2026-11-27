package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.requirement.api.RequirementReadPort;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.security.api.TrustedRequestContext;
import com.yunect.devflow.test.api.TestCaseSearchPort;
import com.yunect.devflow.design.api.DesignArtifactSearchPort;
import com.yunect.devflow.code.internal.BusinessCodeLinkQuery;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects/{projectId}/code-links")
@ConditionalOnExpression("'${devflow.modules.code-reference.enabled:false}' == 'true' && '${devflow.project.api.enabled:false}' == 'true'")
public final class BusinessCodeLinksController {
    private final BusinessCodeLinkQuery links; private final ProjectAccessPort access; private final ProjectContextFactory contexts;
    private final ObjectProvider<RequirementReadPort> requirements; private final ObjectProvider<TestCaseSearchPort> cases; private final ObjectProvider<DesignArtifactSearchPort> designs;
    private com.yunect.devflow.code.internal.GitLabPipelineEvents pipelines;
    @org.springframework.beans.factory.annotation.Autowired(required=false) void setPipelines(com.yunect.devflow.code.internal.GitLabPipelineEvents pipelines){this.pipelines=pipelines;}
    public BusinessCodeLinksController(DataSource ds,ProjectAccessPort access,ProjectContextFactory contexts,ObjectProvider<RequirementReadPort> requirements,ObjectProvider<TestCaseSearchPort> cases,ObjectProvider<DesignArtifactSearchPort> designs){this.links=new BusinessCodeLinkQuery(ds);this.access=access;this.contexts=contexts;this.requirements=requirements;this.cases=cases;this.designs=designs;}
    private long authorize(TrustedRequestContext actor,ProjectRef project,String type,UUID id,boolean edit){access.requireAccess(actor,project,ProjectAction.VIEW);switch(type){case "REQ" -> {if(edit)access.requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);var port=requirements.getIfAvailable();if(port==null)throw new IllegalArgumentException("requirement module unavailable");return port.publicNumber(actor,project,id);}case "DESIGN" -> {if(edit)access.requireAccess(actor,project,ProjectAction.EDIT_REQUIREMENT);var port=designs.getIfAvailable();if(port==null)throw new IllegalArgumentException("design module unavailable");return port.publicNumber(actor,project,id);}case "CASE" -> {if(edit)access.requireAccess(actor,project,ProjectAction.MANAGE_TEST_CASES);var port=cases.getIfAvailable();if(port==null)throw new IllegalArgumentException("test case module unavailable");return port.publicNumber(actor,project,id);}default -> throw new IllegalArgumentException("invalid object type");}}
    @GetMapping("/{type}/{id}/{linkId}/pipelines") public ApiResponse<com.yunect.devflow.code.internal.GitLabPipelineEvents.Page> pipelines(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable String type,@PathVariable UUID id,@PathVariable UUID linkId){if(pipelines==null)throw new IllegalArgumentException("pipeline events unavailable");var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(auth,project);return ApiResponse.success(pipelines.forBusinessReference(project,type,id,linkId,links,()->authorize(actor,project,type,id,false)));}
    @GetMapping("/{type}/{id}") public ApiResponse<BusinessCodeLinkQuery.Page> list(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable String type,@PathVariable UUID id,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){
        var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(auth,project);authorize(actor,project,type,id,false);
        var rows=links.list(project,type,id,after,limit);access.requireAccess(actor,project,ProjectAction.VIEW);return ApiResponse.success(rows);
    }
    public record ProjectEntry(String type, UUID objectId, long number, String title, long version, UUID parentId, Long parentVersion, BusinessCodeLinkQuery.Link link) {}
    public record ProjectResult(List<ProjectEntry> items, UUID nextCursor, boolean incomplete) { public ProjectResult { items=List.copyOf(items); } }
    @GetMapping("/project") public ApiResponse<ProjectResult> project(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) UUID after,@RequestParam(defaultValue="50") int limit){
        var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(auth,project);access.requireAccess(actor,project,ProjectAction.VIEW);var page=links.projectPage(project,after,limit);var visible=new ArrayList<ProjectEntry>();boolean incomplete=false;
        for(var row:page.items()){try{long number=authorize(actor,project,row.type(),row.objectId(),false);String title;long version;UUID parentId=null;Long parentVersion=null;
            switch(row.type()){
                case "REQ" -> {var item=Objects.requireNonNull(requirements.getIfAvailable()).getCurrent(actor,project,row.objectId());title=item.title();version=item.version();}
                case "CASE" -> {var item=Objects.requireNonNull(cases.getIfAvailable()).findCurrent(actor,project,row.objectId());title=item.title();version=item.version();}
                case "DESIGN" -> {var item=Objects.requireNonNull(designs.getIfAvailable()).findCurrent(actor,project,row.objectId());title=item.title();version=item.version();parentId=item.requirementId();parentVersion=item.requirementVersion();}
                default -> throw new IllegalArgumentException("invalid object type");
            }
            authorize(actor,project,row.type(),row.objectId(),false);visible.add(new ProjectEntry(row.type(),row.objectId(),number,title,version,parentId,parentVersion,row.link()));}catch(RuntimeException unavailable){access.requireAccess(actor,project,ProjectAction.VIEW);incomplete=true;}}
        access.requireAccess(actor,project,ProjectAction.VIEW);return ApiResponse.success(new ProjectResult(visible,page.nextCursor(),incomplete));
    }
    public record RevokeInput(UUID requestId,String reason){}
    @PostMapping("/{type}/{id}/{linkId}/revoke") public ApiResponse<Boolean> revoke(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@PathVariable String type,@PathVariable UUID id,@PathVariable UUID linkId,@RequestBody RevokeInput input){if(input==null)throw new IllegalArgumentException("request required");var project=new ProjectRef(new TenantId(tenantId),projectId);var actor=contexts.forProject(auth,project);links.revoke(actor,project,type,id,linkId,input.requestId(),input.reason(),()->authorize(actor,project,type,id,true));return ApiResponse.success(true);}
}
