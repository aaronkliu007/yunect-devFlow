package com.yunect.devflow.app;

import com.yunect.devflow.project.api.*;
import com.yunect.devflow.security.api.*;
import com.yunect.devflow.workitem.api.*;
import com.yunect.devflow.workitem.internal.JdbcWorkItemService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Request-scoped lookup of pre-migrated stores. No mutable or thread-local tenant state. */
final class TenantScopedWorkItemQueryService implements WorkItemQueryService {
    private final TenantModuleDataSources sources;
    private final ProjectAccessPort access;

    TenantScopedWorkItemQueryService(TenantModuleDataSources sources, ProjectAccessPort access) {
        this.sources = Objects.requireNonNull(sources);
        this.access = Objects.requireNonNull(access);
    }

    private JdbcWorkItemService delegate(TrustedRequestContext actor, ProjectRef project) {
        Objects.requireNonNull(project, "project is required");
        var tenant = project.tenantId();
        var workSource = sources.require(actor, tenant, "work-item");
        return new JdbcWorkItemService(workSource, access);
    }
    @Override public List<WorkItemView> list(TrustedRequestContext c, ProjectRef p) { return delegate(c,p).list(c,p); }
    @Override public List<WorkItemStatusCount> statusSummary(TrustedRequestContext c, ProjectRef p) { return delegate(c,p).statusSummary(c,p); }
    @Override public List<WorkItemStatusSummaryEntry> statusSummaryV2(TrustedRequestContext c, ProjectRef p) { return delegate(c,p).statusSummaryV2(c,p); }
    @Override public List<DefectSeveritySummary> defectSeveritySummary(TrustedRequestContext c, ProjectRef p) { return delegate(c,p).defectSeveritySummary(c,p); }
    @Override public long unassignedUnfinishedCount(TrustedRequestContext c, ProjectRef p) { return delegate(c,p).unassignedUnfinishedCount(c,p); }
    @Override public UnknownStatusPage unknownStatusItems(TrustedRequestContext c, ProjectRef p, WorkItemType t, UUID a, int l) { return delegate(c,p).unknownStatusItems(c,p,t,a,l); }
    @Override public WorkItemPlannedDateSummary plannedDateSummary(TrustedRequestContext c, ProjectRef p, LocalDate d) { return delegate(c,p).plannedDateSummary(c,p,d); }
    @Override public WorkItemPage plannedDateItems(TrustedRequestContext c, ProjectRef p, LocalDate d, WorkItemType t, String k, UUID a, int l) { return delegate(c,p).plannedDateItems(c,p,d,t,k,a,l); }
    @Override public PlannedWorkItemPage plannedDateItemsWithPlans(TrustedRequestContext c, ProjectRef p, LocalDate d, WorkItemType t, String k, UUID a, int l) { return delegate(c,p).plannedDateItemsWithPlans(c,p,d,t,k,a,l); }
    @Override public WorkItemView get(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).get(c,p,id); }
    @Override public long publicNumber(TrustedRequestContext c, ProjectRef p, WorkItemId id) { return delegate(c,p).publicNumber(c,p,id); }
    @Override public Map<UUID,Long> publicNumbers(TrustedRequestContext c, ProjectRef p, List<UUID> ids) { return delegate(c,p).publicNumbers(c,p,ids); }
    @Override public WorkItemId findByPublicNumber(TrustedRequestContext c, ProjectRef p, long n) { return delegate(c,p).findByPublicNumber(c,p,n); }
    @Override public Map<UUID,String> titles(TrustedRequestContext c, ProjectRef p, List<UUID> ids) { return delegate(c,p).titles(c,p,ids); }
    @Override public Map<UUID,PlannedWorkItemPage.Entry> batchWithPlans(TrustedRequestContext c, ProjectRef p, List<UUID> ids) { return delegate(c,p).batchWithPlans(c,p,ids); }
    @Override public WorkItemPage workItemPage(TrustedRequestContext c, ProjectRef p, WorkItemType t, UUID b, int l) { return delegate(c,p).workItemPage(c,p,t,b,l); }
    @Override public WorkItemPage searchWorkItems(TrustedRequestContext c, ProjectRef p, WorkItemFilter f, UUID b, int l) { return delegate(c,p).searchWorkItems(c,p,f,b,l); }
    @Override public PlannedWorkItemPage searchWorkItemsWithPlans(TrustedRequestContext c, ProjectRef p, WorkItemFilter f, UUID b, int l) { return delegate(c,p).searchWorkItemsWithPlans(c,p,f,b,l); }
    @Override public PersonalProjectHints personalProjectHints(TrustedRequestContext c, List<ProjectRef> projects) {
        if (projects == null || projects.isEmpty()) throw new IllegalArgumentException("project candidates required");
        return delegate(c, projects.getFirst()).personalProjectHints(c, projects);
    }
    @Override public PersonalWorkPage personalWorkPage(TrustedRequestContext c, ProjectRef p, UUID b, int l) { return delegate(c,p).personalWorkPage(c,p,b,l); }
    @Override public PersonalWorkPage searchPersonalWork(TrustedRequestContext c, ProjectRef p, String k, UUID b, int l) { return delegate(c,p).searchPersonalWork(c,p,k,b,l); }
    @Override public WorkItemPage unfinishedPersonalWork(TrustedRequestContext c, ProjectRef p, UUID b, int l) { return delegate(c,p).unfinishedPersonalWork(c,p,b,l); }
    @Override public PersonalWorkPage unfinishedPersonalWorkWithPlans(TrustedRequestContext c, ProjectRef p, UUID b, int l) { return delegate(c,p).unfinishedPersonalWorkWithPlans(c,p,b,l); }
}
