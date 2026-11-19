package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import com.yunect.devflow.workitem.api.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.yunect.foundation.web.ApiResponse;

/** Aggregates only through module ports and rechecks access for each project. */
@RestController
@RequestMapping("/api/v1/my/work-items")
@ConditionalOnExpression("'${devflow.project.api.enabled:false}' == 'true' && '${devflow.work-item.api.enabled:false}' == 'true'")
public final class PersonalPortfolioController {
    private static final Logger LOG = LoggerFactory.getLogger(PersonalPortfolioController.class);
    private static final int MAX_PAGES = 20, MAX_PROJECTS = 200, PAGE_SIZE = 100, MAX_ITEMS = 10000;
    private final OidcContextFactory identities;
    private final ProjectContextFactory contexts;
    private final TenantMembershipDirectoryPort memberships;
    private final ProjectDirectoryPort projects;
    private final ProjectInvitationPort invitations;
    private final WorkItemQueryService workItems;
    public PersonalPortfolioController(OidcContextFactory identities, ProjectContextFactory contexts, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, WorkItemQueryService workItems) {
        this.identities = identities; this.contexts = contexts; this.memberships = memberships;
        this.projects = projects; this.invitations = invitations; this.workItems = workItems;
    }
    public record Entry(ProjectSummary project, WorkItemView item, WorkItemPriority priority, java.time.LocalDate dueDate) {}
    public record Result(List<Entry> items, boolean incomplete) { public Result { items = List.copyOf(items); } }
    @GetMapping public ApiResponse<Result> list(JwtAuthenticationToken auth) { return ApiResponse.success(collect(auth)); }
    Result collect(JwtAuthenticationToken auth) {
        var actor = identities.authenticatedSubject(auth);
        if (!actor.issuer().equals(actor.issuer().strip()) || !actor.subject().equals(actor.subject().strip())) throw new SecurityException("identity cannot be normalized for filtering");
        var tenants = memberships.choices(actor);
        boolean incomplete = tenants.incomplete();
        var discovered = new LinkedHashMap<ProjectRef, ProjectSummary>();
        for (var tenant : tenants.items()) {
            try {
                var context = identities.create(auth, tenant.id(), UUID.randomUUID().toString());
                String cursor = null;
                for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                    var page = projects.listPage(context, tenant.id(), cursor, PAGE_SIZE);
                    for (var project : page.items()) {
                        if (!discovered.containsKey(project.project()) && discovered.size() >= MAX_PROJECTS) { incomplete = true; break; }
                        discovered.putIfAbsent(project.project(), project);
                    }
                    if (page.nextCursor() == null) break;
                    if (Objects.equals(cursor, page.nextCursor()) || pageNo == MAX_PAGES - 1 || discovered.size() >= MAX_PROJECTS) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
            } catch (RuntimeException failure) { LOG.warn("Personal portfolio project discovery failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
            try {
                var context = identities.create(auth, tenant.id(), UUID.randomUUID().toString());
                ProjectInvitationCursor cursor = null;
                for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                    var page = invitations.incomingPage(context, tenant.id(), cursor, PAGE_SIZE);
                    for (var invitation : page.items()) {
                        if (invitation.status() != InvitationStatus.ACCEPTED) continue;
                        if (!discovered.containsKey(invitation.project()) && discovered.size() >= MAX_PROJECTS) { incomplete = true; break; }
                        discovered.putIfAbsent(invitation.project(), new ProjectSummary(invitation.project(), ""));
                    }
                    if (page.nextCursor() == null) break;
                    if (Objects.equals(cursor, page.nextCursor()) || pageNo == MAX_PAGES - 1 || discovered.size() >= MAX_PROJECTS) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
            } catch (RuntimeException failure) { LOG.warn("Personal portfolio invitation discovery failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
        }
        var result = new ArrayList<Entry>();
        for (var project : discovered.keySet()) {
            var projectRows = new ArrayList<PersonalWorkPage.Entry>();
            try {
                var context = contexts.forProject(auth, project);
                var summary = projects.get(context, project);
                UUID cursor = null;
                for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                    var page = workItems.personalWorkPage(context, project, cursor, PAGE_SIZE);
                    projectRows.addAll(page.items());
                    if (page.nextCursor() == null) break;
                    if (Objects.equals(cursor, page.nextCursor()) || pageNo == MAX_PAGES - 1) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
                projects.get(contexts.forProject(auth, project), project);
                for (var item : projectRows) {
                    if (result.size() >= MAX_ITEMS) { incomplete = true; break; }
                    result.add(new Entry(summary, item.item(), item.priority(), item.dueDate()));
                }
                if (result.size() >= MAX_ITEMS) { incomplete = true; break; }
            } catch (RuntimeException failure) { LOG.warn("Personal portfolio project read failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
        }
        return new Result(result, incomplete);
    }
}
