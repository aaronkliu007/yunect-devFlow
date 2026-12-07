package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.project.internal.JdbcProjectAccessService;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.tenant.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.WorkItemAcknowledgementService;
import com.yunect.devflow.workitem.internal.WorkItemReturnService;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import javax.sql.DataSource;

abstract class TenantScopedHandoffBase {
    private final TenantModuleDataSources sources;
    private final TenantRegistryPort tenants;
    private final TenantMembershipPort memberships;
    private final Function<DataSource, ProjectGuestAccessPort> guests;
    TenantScopedHandoffBase(TenantModuleDataSources sources, TenantRegistryPort tenants,
            TenantMembershipPort memberships, Function<DataSource, ProjectGuestAccessPort> guests) {
        this.sources = Objects.requireNonNull(sources); this.tenants = Objects.requireNonNull(tenants);
        this.memberships = Objects.requireNonNull(memberships); this.guests = Objects.requireNonNull(guests);
    }
    record Resources(DataSource work, JdbcProjectAccessService access) {}
    Resources resources(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        var projectSource = sources.require(actor, project.tenantId(), "project");
        var workSource = sources.require(actor, project.tenantId(), "work-item");
        var access = new JdbcProjectAccessService(projectSource, new TenantBoundaryGuard(), tenants, memberships,
                Objects.requireNonNull(guests.apply(projectSource), "guest access is required"));
        return new Resources(workSource, access);
    }
}

abstract class TenantScopedCoreHandoffBase {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;
    TenantScopedCoreHandoffBase(TenantModuleDataSources sources, ProjectAccessPort access) {
        this.sources=Objects.requireNonNull(sources);this.access=Objects.requireNonNull(access);
    }
    record Resources(DataSource work, ProjectAccessPort access) { }
    Resources resources(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        return new Resources(sources.require(actor, project.tenantId(), "work-item"), access);
    }
}

final class TenantScopedWorkItemReturnService extends TenantScopedCoreHandoffBase implements WorkItemReturnPort {
    private final ProjectSubjectEligibilityPort eligibility;
    TenantScopedWorkItemReturnService(TenantModuleDataSources sources, ProjectAccessPort access, ProjectSubjectEligibilityPort eligibility) { super(sources,access); this.eligibility=Objects.requireNonNull(eligibility); }
    private WorkItemReturnService delegate(TrustedRequestContext c, ProjectRef p) { var r=resources(c,p); return new WorkItemReturnService(r.work(),r.access(),eligibility); }
    @Override public Availability availability(TrustedRequestContext c, ProjectRef p, WorkItemId i) { return delegate(c,p).availability(c,p,i); }
    @Override public Receipt returnTo(TrustedRequestContext c, ProjectRef p, WorkItemId i, long v, SubjectRef recipient, String reason, String expectation, LocalDate date, UUID request) { return delegate(c,p).returnTo(c,p,i,v,recipient,reason,expectation,date,request); }
    @Override public Receipt transferTo(TrustedRequestContext c, ProjectRef p, WorkItemId i, long v, SubjectRef recipient, String reason, String expectation, LocalDate date, UUID request) { return delegate(c,p).transferTo(c,p,i,v,recipient,reason,expectation,date,request); }
    @Override public Page history(TrustedRequestContext c, ProjectRef p, WorkItemId i, Long before, int limit) { return delegate(c,p).history(c,p,i,before,limit); }
    @Override public Map<UUID,HandoffSummary> currentHandoffs(TrustedRequestContext c, ProjectRef p, List<UUID> ids) { return delegate(c,p).currentHandoffs(c,p,ids); }
}

final class TenantScopedWorkItemAcknowledgementService extends TenantScopedCoreHandoffBase implements WorkItemAcknowledgementPort {
    TenantScopedWorkItemAcknowledgementService(TenantModuleDataSources sources, ProjectAccessPort access) { super(sources,access); }
    private WorkItemAcknowledgementService delegate(TrustedRequestContext c, ProjectRef p) { var r=resources(c,p); return new WorkItemAcknowledgementService(r.work(),r.access()); }
    @Override public HistoryPage history(TrustedRequestContext c, ProjectRef p, WorkItemId i, Long before, int limit) { return delegate(c,p).history(c,p,i,before,limit); }
    @Override public Map<UUID,WorkItemAcknowledgement> currentForAssignee(TrustedRequestContext c, ProjectRef p, List<UUID> ids) { return delegate(c,p).currentForAssignee(c,p,ids); }
    @Override public WorkItemAcknowledgement current(TrustedRequestContext c, ProjectRef p, WorkItemId i) { return delegate(c,p).current(c,p,i); }
    @Override public WorkItemAcknowledgement acknowledge(TrustedRequestContext c, ProjectRef p, WorkItemId i, long version, UUID request) { return delegate(c,p).acknowledge(c,p,i,version,request); }
}
