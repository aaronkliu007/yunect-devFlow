package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.oidc.OidcContextFactory;
import com.yunect.devflow.security.api.TenantId;
import com.yunect.devflow.tenant.api.TenantMembershipDirectoryPort;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

final class PersonalProjectDiscovery {
    private static final Logger LOG = LoggerFactory.getLogger(PersonalProjectDiscovery.class);
    private static final int MAX_PAGES = 20, MAX_PROJECTS = 200, PAGE_SIZE = 100;
    record Result(List<ProjectRef> projects, boolean incomplete) {}
    static Result discover(JwtAuthenticationToken auth, OidcContextFactory identities, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations) {
        return discover(auth,identities,memberships,projects,invitations,null);
    }
    static Result discover(JwtAuthenticationToken auth, OidcContextFactory identities, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, TenantId scope) {
        return discover(auth,identities,memberships,projects,invitations,scope,MAX_PROJECTS);
    }
    static Result discover(JwtAuthenticationToken auth, OidcContextFactory identities, TenantMembershipDirectoryPort memberships,
            ProjectDirectoryPort projects, ProjectInvitationPort invitations, TenantId scope, int projectLimit) {
        if(projectLimit<1 || projectLimit>1000)throw new IllegalArgumentException("invalid project discovery limit");
        var tenants = memberships.choices(identities.authenticatedSubject(auth));
        boolean incomplete = tenants.incomplete();
        var discovered = new LinkedHashMap<ProjectRef, ProjectSummary>();
        for (var tenant : tenants.items()) {
            if (scope==null || scope.equals(tenant.id())) try {
                var context = identities.create(auth, tenant.id(), UUID.randomUUID().toString());
                String cursor = null;
                for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                    var page = projects.listPage(context, tenant.id(), cursor, PAGE_SIZE);
                    for (var project : page.items()) {
                        if (!discovered.containsKey(project.project()) && discovered.size() >= projectLimit) { incomplete = true; break; }
                        discovered.putIfAbsent(project.project(), project);
                    }
                    if (page.nextCursor() == null) break;
                    if (Objects.equals(cursor, page.nextCursor()) || pageNo == MAX_PAGES - 1 || discovered.size() >= projectLimit) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
            } catch (RuntimeException failure) { LOG.warn("Personal portfolio project discovery failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
            try {
                var context = identities.create(auth, tenant.id(), UUID.randomUUID().toString());
                ProjectInvitationCursor cursor = null;
                for (int pageNo = 0; pageNo < MAX_PAGES; pageNo++) {
                    var page = invitations.incomingPage(context, tenant.id(), cursor, PAGE_SIZE);
                    for (var invitation : page.items()) {
                        if (invitation.status() != InvitationStatus.ACCEPTED || scope!=null && !scope.equals(invitation.project().tenantId())) continue;
                        if (!discovered.containsKey(invitation.project()) && discovered.size() >= projectLimit) { incomplete = true; break; }
                        discovered.putIfAbsent(invitation.project(), new ProjectSummary(invitation.project(), ""));
                    }
                    if (page.nextCursor() == null) break;
                    if (Objects.equals(cursor, page.nextCursor()) || pageNo == MAX_PAGES - 1 || discovered.size() >= projectLimit) { incomplete = true; break; }
                    cursor = page.nextCursor();
                }
            } catch (RuntimeException failure) { LOG.warn("Personal portfolio invitation discovery failed: {}", failure.getClass().getSimpleName()); incomplete = true; }
        }
        return new Result(List.copyOf(discovered.keySet()), incomplete);
    }
}
