package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Autowired;
import com.yunect.devflow.security.local.LocalAccountStore;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

@RestController
@RequestMapping("/api/v1/tenants/{tenantId}/projects")
@ConditionalOnProperty(prefix = "devflow.project.api", name = "enabled", havingValue = "true")
public final class ProjectController {
    private final OidcContextFactory contexts;
    private final ProjectContextFactory projectContexts;
    private final ProjectDirectoryPort projects;
    private final ProjectAccessPort access;
    private LocalAccountStore localAccounts;
    private ProjectSubjectEligibilityPort eligibility;
    @Autowired(required=false) void localDirectory(LocalAccountStore accounts,ProjectSubjectEligibilityPort eligibility){this.localAccounts=accounts;this.eligibility=eligibility;}
    public ProjectController(OidcContextFactory contexts, ProjectContextFactory projectContexts, ProjectDirectoryPort projects, ProjectAccessPort access) { this.contexts = contexts; this.projectContexts = projectContexts; this.projects = projects; this.access = access; }
    public record CreateInput(String projectId, String name) {}
    public record PermissionsInput(String issuer, String subject, Set<ProjectAction> permissions, Long expectedRevision) {}
    public record MemberInput(String issuer, String subject) {}
    public record LocalNamesInput(List<UUID> ids) { }
    @PostMapping("/{projectId}/members/local-names") public ApiResponse<Map<UUID,String>> localNames(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestBody LocalNamesInput input) {
        if(input==null || input.ids()==null || input.ids().size()>100 || input.ids().stream().anyMatch(Objects::isNull))throw new IllegalArgumentException("invalid accounts");
        var project=new ProjectRef(new TenantId(tenantId),projectId);var context=projectContexts.forProject(auth,project);access.requireAccess(context,project,ProjectAction.VIEW);
        if(localAccounts==null||eligibility==null)return ApiResponse.success(Map.of());
        var permitted=input.ids().stream().distinct().filter(id->eligibility.canView(new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,id.toString(),true),project)).toList();
        var names=localAccounts.displayNames(permitted);access.requireAccess(context,project,ProjectAction.VIEW);return ApiResponse.success(names);
    }
    @GetMapping("/{projectId}/members/granted") public ApiResponse<ProjectGrantedMemberPage> grantedMembers(JwtAuthenticationToken auth,@PathVariable String tenantId,@PathVariable String projectId,@RequestParam(required=false) String afterIssuer,@RequestParam(required=false) String afterSubject,@RequestParam(defaultValue="50") int limit) {
        if((afterIssuer==null)!=(afterSubject==null))throw new IllegalArgumentException("complete member cursor required");
        var project=new ProjectRef(new TenantId(tenantId),projectId);var cursor=afterIssuer==null?null:new ProjectMemberCursor(afterIssuer,afterSubject);
        return ApiResponse.success(projects.grantedMembers(projectContexts.forProject(auth,project),project,cursor,limit));
    }
    @GetMapping("/{projectId}/members/choices") public ApiResponse<ProjectMemberChoices> members(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestParam(defaultValue = "") String query, @RequestParam(required = false) String purpose) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        if (purpose != null && !Set.of("verification", "testing", "requirement-acceptance", "work-item-return").contains(purpose)) throw new IllegalArgumentException("invalid member choice purpose");
        var context = projectContexts.forProject(auth, project);
        var found="work-item-return".equals(purpose) ? projects.searchMembersForWorkItemReturn(context, project, query) : purpose == null ? projects.searchMembers(context, project, query) : "testing".equals(purpose) ? projects.searchMembersForTesting(context, project, query) : "requirement-acceptance".equals(purpose) ? projects.searchMembersForRequirementAcceptance(context, project, query) : projects.searchMembersForVerification(context, project, query);
        if("work-item-return".equals(purpose))found=new ProjectMemberChoices(found.members().stream().filter(member->!context.subject().issuer().equals(member.issuer())||!context.subject().subject().equals(member.subject())).toList(),found.incomplete());
        if(localAccounts==null || eligibility==null)return ApiResponse.success(found);
        var ids=found.members().stream().filter(item->LocalSecurityConfiguration.LOCAL_ISSUER.equals(item.issuer())).map(item->{try{return UUID.fromString(item.subject());}catch(IllegalArgumentException invalid){return null;}}).filter(Objects::nonNull).toList();
        var names=localAccounts.displayNames(ids);var merged=new LinkedHashMap<String,ProjectMemberChoice>();
        found.members().forEach(item->{String name=null;if(LocalSecurityConfiguration.LOCAL_ISSUER.equals(item.issuer()))try{name=names.get(UUID.fromString(item.subject()));}catch(IllegalArgumentException ignored){}merged.put(item.issuer()+"\0"+item.subject(),new ProjectMemberChoice(item.issuer(),item.subject(),name));});
        var local=query==null || query.isBlank() || query.strip().length()>80?List.<LocalAccountStore.AccountChoice>of():localAccounts.search(query);ProjectAction action=switch(purpose==null?"":purpose){case "verification" -> ProjectAction.VERIFY_DEFECT;case "testing" -> ProjectAction.EXECUTE_TESTS;case "requirement-acceptance" -> ProjectAction.EDIT_REQUIREMENT;case "work-item-return" -> ProjectAction.UPDATE_WORK_ITEM;default -> null;};
        for(var account:local){var subject=new SubjectRef(LocalSecurityConfiguration.LOCAL_ISSUER,account.id().toString(),true);if("work-item-return".equals(purpose)&&context.subject().issuer().equals(subject.issuer())&&context.subject().subject().equals(subject.subject()))continue;
            if(action==null?eligibility.canView(subject,project):eligibility.canPerform(subject,project,action))merged.put(subject.issuer()+"\0"+subject.subject(),new ProjectMemberChoice(subject.issuer(),subject.subject(),account.displayName()));}
        access.requireAccess(context,project,ProjectAction.VIEW);var rows=List.copyOf(merged.values());
        return ApiResponse.success(new ProjectMemberChoices(rows.subList(0,Math.min(20,rows.size())),found.incomplete() || local.size()>100 || rows.size()>20));
    }
    @GetMapping("/{projectId}/my-permissions") public ApiResponse<Set<ProjectAction>> myPermissions(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        var context = projectContexts.forProject(auth, project);
        access.requireAccess(context, project, ProjectAction.VIEW);
        var result = EnumSet.noneOf(ProjectAction.class);
        for (var action : ProjectAction.values()) {
            try { access.requireAccess(context, project, action); result.add(action); }
            catch (ProjectAccessDeniedException denied) { /* The caller does not have this action. */ }
        }
        access.requireAccess(context, project, ProjectAction.VIEW);
        return ApiResponse.success(result);
    }
    @GetMapping("/{projectId}/summary") public ApiResponse<ProjectSummary> summary(JwtAuthenticationToken auth, @PathVariable String tenantId, @PathVariable String projectId) {
        var project = new ProjectRef(new TenantId(tenantId), projectId);
        return ApiResponse.success(projects.get(projectContexts.forProject(auth, project), project));
    }
    @GetMapping public ApiResponse<List<ProjectSummary>> list(JwtAuthenticationToken auth, @PathVariable String tenantId) {
        var tenant = new TenantId(tenantId);
        return ApiResponse.success(projects.list(contexts.create(auth, tenant, UUID.randomUUID().toString()), tenant));
    }
    @GetMapping("/page") public ApiResponse<ProjectPage> page(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @RequestParam(required = false) String after, @RequestParam(defaultValue = "100") int limit) {
        var tenant = new TenantId(tenantId);
        return ApiResponse.success(projects.listPage(contexts.create(auth, tenant, UUID.randomUUID().toString()), tenant, after, limit));
    }
    @PostMapping public ApiResponse<ProjectSummary> create(JwtAuthenticationToken auth, @PathVariable String tenantId, @RequestBody CreateInput input) {
        if (input.projectId() == null || input.name() == null) throw new IllegalArgumentException("project identifier and name required");
        var tenant = new TenantId(tenantId);
        return ApiResponse.success(projects.create(contexts.create(auth, tenant, UUID.randomUUID().toString()), new ProjectRef(tenant, input.projectId()), input.name()));
    }
    @PostMapping("/{projectId}/members/permissions/query") public ApiResponse<ProjectMemberPermissions> queryPermissions(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId, @RequestBody MemberInput input) {
        if (input.issuer() == null || input.subject() == null) throw new IllegalArgumentException("member required");
        var tenant = new TenantId(tenantId);
        var project = new ProjectRef(tenant, projectId);
        return ApiResponse.success(projects.memberPermissions(projectContexts.forProject(auth, project), project, new SubjectRef(input.issuer(), input.subject(), true)));
    }
    @PutMapping("/{projectId}/members/permissions") public ApiResponse<ProjectMemberPermissions> permissions(JwtAuthenticationToken auth, @PathVariable String tenantId,
            @PathVariable String projectId, @RequestBody PermissionsInput input) {
        if (input.issuer() == null || input.subject() == null || input.permissions() == null || input.expectedRevision() == null || input.permissions().stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("member and permissions required");
        var tenant = new TenantId(tenantId);
        var project = new ProjectRef(tenant, projectId);
        return ApiResponse.success(projects.replacePermissions(projectContexts.forProject(auth, project), project,
                new SubjectRef(input.issuer(), input.subject(), true), input.permissions(), input.expectedRevision()));
    }
    @GetMapping("/{projectId}/permission-history") public ApiResponse<List<ProjectPermissionChange>> history(JwtAuthenticationToken auth,
            @PathVariable String tenantId, @PathVariable String projectId) {
        var tenant = new TenantId(tenantId);
        var project = new ProjectRef(tenant, projectId);
        return ApiResponse.success(projects.history(projectContexts.forProject(auth, project), project));
    }
}
