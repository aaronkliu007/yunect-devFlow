package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectAccessService;
import com.yunect.devflow.project.internal.JdbcProjectInvitationService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import javax.sql.DataSource;

/** Routes project invitation operations and merges recipient inboxes across configured project stores. */
final class TenantScopedProjectInvitations implements ProjectInvitationPort {
    private final TenantModuleDataSources sources;
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;
    private final Function<DataSource,ProjectGuestAccessPort> guests;
    private final TenantBoundaryGuard guard = new TenantBoundaryGuard();

    TenantScopedProjectInvitations(TenantModuleDataSources sources, TenantRegistryPort tenants,
            TenantMembershipPort memberships, Function<DataSource,ProjectGuestAccessPort> guests) {
        this.sources=Objects.requireNonNull(sources); this.tenants=Objects.requireNonNull(tenants);
        this.memberships=Objects.requireNonNull(memberships); this.guests=Objects.requireNonNull(guests);
    }
    private ProjectInvitationPort service(DataSource source) {
        var access=new JdbcProjectAccessService(source,guard,tenants,memberships,Objects.requireNonNull(guests.apply(source)));
        return new JdbcProjectInvitationService(source,access,tenants,memberships,guard);
    }
    private ProjectInvitationPort managerService(TrustedRequestContext manager, ProjectRef project) {
        Objects.requireNonNull(project,"project is required");
        return service(sources.require(manager,project.tenantId(),"project"));
    }
    private void requireHome(TrustedRequestContext actor, TenantId home) {
        guard.requireTenant(actor,home);
        var active=tenants.findById(home).filter(t -> t.id().equals(home) && t.status()==TenantStatus.ACTIVE).isPresent();
        if (!active || !memberships.isAllowed(actor.subject(),home)) throw new TenantAccessDeniedException("home tenant unavailable");
    }
    @Override public ProjectInvitation invite(TrustedRequestContext a, ProjectRef p, UUID id, SubjectRef target, TenantId home, Set<ProjectAction> actions, Instant expiry) { return managerService(a,p).invite(a,p,id,target,home,actions,expiry); }
    @Override public ProjectInvitation accept(TrustedRequestContext a, ProjectRef p, UUID id) {
        Objects.requireNonNull(p,"project is required");
        if (a==null) throw new TenantAccessDeniedException("trusted context is required");
        requireHome(a,a.tenantId());
        return service(sources.projectSourceForInvitation(p.tenantId())).accept(a,p,id);
    }
    @Override public void revoke(TrustedRequestContext a, ProjectRef p, UUID id) { managerService(a,p).revoke(a,p,id); }
    @Override public List<ProjectInvitation> managed(TrustedRequestContext a, ProjectRef p) { return managerService(a,p).managed(a,p); }
    @Override public ProjectManagedInvitationPage managedPage(TrustedRequestContext a, ProjectRef p, ProjectManagedInvitationCursor after, int limit) { return managerService(a,p).managedPage(a,p,after,limit); }
    @Override public List<ProjectInvitationEvent> history(TrustedRequestContext a, ProjectRef p, UUID id) { return managerService(a,p).history(a,p,id); }

    @Override public List<ProjectInvitation> incoming(TrustedRequestContext a, TenantId home) { return incomingPage(a,home,null,100).items(); }
    @Override public ProjectInvitationPage incomingPage(TrustedRequestContext a, TenantId home, ProjectInvitationCursor after, int limit) {
        if (limit<1 || limit>100) throw new IllegalArgumentException("invalid invitation page size");
        requireHome(a,home);
        var values=new ArrayList<ProjectInvitation>(); boolean moreInStore=false;
        for (var source : sources.projectSourcesForInvitations()) {
            var page=service(source).incomingPage(a,home,after,limit);
            values.addAll(page.items()); moreInStore |= page.nextCursor()!=null;
        }
        values.sort((left,right) -> {
            int owner=compare(left.project().tenantId().value(),right.project().tenantId().value());
            if (owner!=0) return owner;
            int project=compare(left.project().localId(),right.project().localId());
            return project!=0 ? project : compare(left.id().toString(),right.id().toString());
        });
        requireHome(a,home);
        var selected=List.copyOf(values.subList(0,Math.min(limit,values.size())));
        var last=selected.isEmpty()?null:selected.getLast();
        var next=last!=null && (moreInStore || values.size()>limit)
                ? new ProjectInvitationCursor(last.project().tenantId().value(),last.project().localId(),last.id()) : null;
        return new ProjectInvitationPage(selected,next);
    }
    private static int compare(String left,String right) {
        return Arrays.compareUnsigned(left.getBytes(StandardCharsets.UTF_8),right.getBytes(StandardCharsets.UTF_8));
    }
}
