package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectAccessService;
import com.yunect.devflow.project.internal.JdbcProjectDirectory;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import javax.sql.DataSource;

/** Routes project directory operations to the caller's explicitly authorized tenant. */
final class TenantScopedProjectDirectory implements ProjectDirectoryPort {
    private final TenantModuleDataSources sources;
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;
    private final TenantAdministrationPort admins;
    private final Function<DataSource, ProjectGuestAccessPort> guests;

    TenantScopedProjectDirectory(TenantModuleDataSources sources, TenantRegistryPort tenants,
            TenantMembershipPort memberships, TenantAdministrationPort admins, Function<DataSource, ProjectGuestAccessPort> guests) {
        this.sources=Objects.requireNonNull(sources); this.tenants=Objects.requireNonNull(tenants);
        this.memberships=Objects.requireNonNull(memberships); this.admins=Objects.requireNonNull(admins);
        this.guests=Objects.requireNonNull(guests);
    }

    private ProjectDirectoryPort delegate(TrustedRequestContext actor, TenantId tenant) {
        var source=sources.require(actor,tenant,"project");
        var access=new JdbcProjectAccessService(source,new TenantBoundaryGuard(),tenants,memberships,
                Objects.requireNonNull(guests.apply(source),"guest access is required"));
        return new JdbcProjectDirectory(source,access,tenants,memberships,admins,new TenantBoundaryGuard(),access);
    }
    private ProjectDirectoryPort delegate(TrustedRequestContext actor, ProjectRef project) {
        return delegate(actor,Objects.requireNonNull(project,"project is required").tenantId());
    }
    @Override public ProjectSummary create(TrustedRequestContext a, ProjectRef p, String name) { return delegate(a,p).create(a,p,name); }
    @Override public ProjectSummary get(TrustedRequestContext a, ProjectRef p) { return delegate(a,p).get(a,p); }
    @Override public void requireVisibleAll(TrustedRequestContext a,List<ProjectRef> projects) {
        Objects.requireNonNull(projects);if(projects.isEmpty())return;
        var first=Objects.requireNonNull(projects.getFirst());
        if(projects.stream().anyMatch(p->p==null || !p.tenantId().equals(first.tenantId()))) {ProjectDirectoryPort.super.requireVisibleAll(a,projects);return;}
        delegate(a,first).requireVisibleAll(a,projects);
    }
    @Override public List<ProjectSummary> list(TrustedRequestContext a, TenantId t) { return delegate(a,t).list(a,t); }
    @Override public ProjectPage listPage(TrustedRequestContext a, TenantId t, String after, int limit) { return delegate(a,t).listPage(a,t,after,limit); }
    @Override public ProjectMemberChoices searchMembers(TrustedRequestContext a, ProjectRef p, String query) { return delegate(a,p).searchMembers(a,p,query); }
    @Override public ProjectMemberChoices searchMembersForVerification(TrustedRequestContext a, ProjectRef p, String query) { return delegate(a,p).searchMembersForVerification(a,p,query); }
    @Override public ProjectMemberChoices searchMembersForRequirementAcceptance(TrustedRequestContext a, ProjectRef p, String query) { return delegate(a,p).searchMembersForRequirementAcceptance(a,p,query); }
    @Override public ProjectMemberChoices searchMembersForWorkItemReturn(TrustedRequestContext a, ProjectRef p, String query) { return delegate(a,p).searchMembersForWorkItemReturn(a,p,query); }
    @Override public ProjectMemberChoices searchMembersForTesting(TrustedRequestContext a, ProjectRef p, String query) { return delegate(a,p).searchMembersForTesting(a,p,query); }
    @Override public ProjectGrantedMemberPage grantedMembers(TrustedRequestContext a, ProjectRef p, ProjectMemberCursor after, int limit) { return delegate(a,p).grantedMembers(a,p,after,limit); }
    @Override public ProjectVisibleSubjectPage visibleSubjects(TrustedRequestContext a,ProjectRef p,String issuer,String after,int limit) { return delegate(a,p).visibleSubjects(a,p,issuer,after,limit); }
    @Override public ProjectMemberPermissions memberPermissions(TrustedRequestContext a, ProjectRef p, SubjectRef target) { return delegate(a,p).memberPermissions(a,p,target); }
    @Override public ProjectMemberPermissions replacePermissions(TrustedRequestContext a, ProjectRef p, SubjectRef target, Set<ProjectAction> permissions, long revision) { return delegate(a,p).replacePermissions(a,p,target,permissions,revision); }
    @Override public List<ProjectPermissionChange> history(TrustedRequestContext a, ProjectRef p) { return delegate(a,p).history(a,p); }
}
